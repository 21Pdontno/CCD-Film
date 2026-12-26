#pragma once

#include <algorithm>
#include <atomic>
#include <condition_variable>
#include <functional>
#include <mutex>
#include <thread>
#include <vector>

namespace lx3 {

// Lightweight persistent C++17 worker pool for row-parallel image rendering & warping.
// Eliminates per-frame std::thread spawn/join overhead and safely falls back inline on re-entry.
class ThreadPool {
public:
    static ThreadPool& instance() {
        static ThreadPool pool;
        return pool;
    }

    unsigned int workerCount() const { return numWorkers_; }

    template <typename Fn>
    void parallelFor(int begin, int end, int minChunk, Fn&& fn) {
        const int total = end - begin;
        if (total <= 0) return;
        if (numWorkers_ <= 1 || total <= minChunk || isWorkerThread_) {
            fn(begin, end);
            return;
        }

        const int tasks = std::min(static_cast<int>(numWorkers_), (total + minChunk - 1) / minChunk);
        if (tasks <= 1) {
            fn(begin, end);
            return;
        }

        const int chunk = (total + tasks - 1) / tasks;
        std::atomic<int> nextTask{0};
        std::atomic<int> remaining{tasks};
        std::mutex doneMtx;
        std::condition_variable doneCv;

        auto runChunk = [&]() {
            while (true) {
                int idx = nextTask.fetch_add(1, std::memory_order_relaxed);
                if (idx >= tasks) break;
                int y0 = begin + idx * chunk;
                int y1 = std::min(end, y0 + chunk);
                if (y0 < y1) fn(y0, y1);
            }
        };

        {
            std::lock_guard<std::mutex> lk(mtx_);
            for (int t = 0; t < tasks - 1; ++t) {
                queue_.push_back([&]() {
                    runChunk();
                    if (remaining.fetch_sub(1, std::memory_order_acq_rel) == 1) {
                        std::lock_guard<std::mutex> dlk(doneMtx);
                        doneCv.notify_one();
                    }
                });
            }
        }
        cv_.notify_all();

        // Calling thread also participates to avoid wasting a core
        runChunk();
        if (remaining.fetch_sub(1, std::memory_order_acq_rel) > 1) {
            std::unique_lock<std::mutex> dlk(doneMtx);
            doneCv.wait(dlk, [&]() { return remaining.load(std::memory_order_acquire) == 0; });
        }
    }

private:
    ThreadPool() {
        unsigned int hw = std::thread::hardware_concurrency();
        if (hw < 2) hw = 2;
        if (hw > 8) hw = 8;
        numWorkers_ = hw;
        workers_.reserve(numWorkers_ - 1);
        for (unsigned int i = 0; i < numWorkers_ - 1; ++i) {
            workers_.emplace_back([this]() {
                isWorkerThread_ = true;
                while (true) {
                    std::function<void()> job;
                    {
                        std::unique_lock<std::mutex> lk(mtx_);
                        cv_.wait(lk, [this]() { return stop_ || !queue_.empty(); });
                        if (stop_ && queue_.empty()) return;
                        job = std::move(queue_.back());
                        queue_.pop_back();
                    }
                    job();
                }
            });
        }
    }

    ~ThreadPool() {
        {
            std::lock_guard<std::mutex> lk(mtx_);
            stop_ = true;
        }
        cv_.notify_all();
        for (auto& t : workers_) {
            if (t.joinable()) t.join();
        }
    }

    unsigned int numWorkers_ = 1;
    std::vector<std::thread> workers_;
    std::vector<std::function<void()>> queue_;
    std::mutex mtx_;
    std::condition_variable cv_;
    bool stop_ = false;
    static inline thread_local bool isWorkerThread_ = false;
};

template <typename Fn>
inline void parallelFor(int begin, int end, int minChunk, Fn&& fn) {
    ThreadPool::instance().parallelFor(begin, end, minChunk, std::forward<Fn>(fn));
}

} // namespace lx3
