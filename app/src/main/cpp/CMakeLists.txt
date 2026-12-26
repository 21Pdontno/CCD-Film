cmake_minimum_required(VERSION 3.22.1)
project(lx3mfilm LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(LIBRAW_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/LibRaw-0.22.3)

# The original NO_JPEG build rejected some Kodak files and lossy JPEG DNGs.
set(JPEG_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/jpeg-10)
if(NOT EXISTS "${JPEG_DIR}/jpeglib.h")
    include(FetchContent)
    FetchContent_Declare(ijg
        URL https://www.ijg.org/files/jpegsrc.v10.tar.gz
        URL_HASH SHA256=8b9eaa13242690ebd03e1728ab1edf97a81a78ed6e83624d493655f31ac95ab5)
    FetchContent_MakeAvailable(ijg)
    set(JPEG_DIR ${ijg_SOURCE_DIR})
endif()
configure_file(${JPEG_DIR}/jconfig.txt ${CMAKE_CURRENT_BINARY_DIR}/jconfig.h COPYONLY)
set(JPEG_SOURCES
    jaricom.c jcapimin.c jcapistd.c jcarith.c jccoefct.c jccolor.c jcdctmgr.c
    jchuff.c jcinit.c jcmainct.c jcmarker.c jcmaster.c jcomapi.c jcparam.c
    jcprepct.c jcsample.c jctrans.c jdapimin.c jdapistd.c jdarith.c jdatadst.c
    jdatasrc.c jdcoefct.c jdcolor.c jddctmgr.c jdhuff.c jdinput.c jdmainct.c
    jdmarker.c jdmaster.c jdmerge.c jdpostct.c jdsample.c jdtrans.c jerror.c
    jfdctflt.c jfdctfst.c jfdctint.c jidctflt.c jidctfst.c jidctint.c jquant1.c
    jquant2.c jutils.c jmemmgr.c jmemnobs.c)
list(TRANSFORM JPEG_SOURCES PREPEND "${JPEG_DIR}/")
add_library(ijg_static STATIC ${JPEG_SOURCES})
target_include_directories(ijg_static PUBLIC ${JPEG_DIR} ${CMAKE_CURRENT_BINARY_DIR})
target_compile_options(ijg_static PRIVATE -O3 -w)

set(LIBRAW_SOURCES
    ${LIBRAW_DIR}/src/libraw_c_api.cpp
    ${LIBRAW_DIR}/src/libraw_datastream.cpp
    ${LIBRAW_DIR}/src/decoders/canon_600.cpp
    ${LIBRAW_DIR}/src/decoders/crx.cpp
    ${LIBRAW_DIR}/src/decoders/pana8.cpp
    ${LIBRAW_DIR}/src/decoders/sonycc.cpp
    ${LIBRAW_DIR}/src/decoders/olympus14.cpp
    ${LIBRAW_DIR}/src/decompressors/losslessjpeg.cpp
    ${LIBRAW_DIR}/src/decoders/decoders_dcraw.cpp
    ${LIBRAW_DIR}/src/decoders/decoders_libraw_dcrdefs.cpp
    ${LIBRAW_DIR}/src/decoders/decoders_libraw.cpp
    ${LIBRAW_DIR}/src/decoders/dng.cpp
    ${LIBRAW_DIR}/src/decoders/fp_dng.cpp
    ${LIBRAW_DIR}/src/decoders/fuji_compressed.cpp
    ${LIBRAW_DIR}/src/decoders/generic.cpp
    ${LIBRAW_DIR}/src/decoders/kodak_decoders.cpp
    ${LIBRAW_DIR}/src/decoders/load_mfbacks.cpp
    ${LIBRAW_DIR}/src/decoders/smal.cpp
    ${LIBRAW_DIR}/src/decoders/unpack_thumb.cpp
    ${LIBRAW_DIR}/src/decoders/unpack.cpp
    ${LIBRAW_DIR}/src/demosaic/aahd_demosaic.cpp
    ${LIBRAW_DIR}/src/demosaic/ahd_demosaic.cpp
    ${LIBRAW_DIR}/src/demosaic/dcb_demosaic.cpp
    ${LIBRAW_DIR}/src/demosaic/dht_demosaic.cpp
    ${LIBRAW_DIR}/src/demosaic/misc_demosaic.cpp
    ${LIBRAW_DIR}/src/demosaic/xtrans_demosaic.cpp
    ${LIBRAW_DIR}/src/integration/dngsdk_glue.cpp
    ${LIBRAW_DIR}/src/integration/rawspeed_glue.cpp
    ${LIBRAW_DIR}/src/metadata/adobepano.cpp
    ${LIBRAW_DIR}/src/metadata/canon.cpp
    ${LIBRAW_DIR}/src/metadata/ciff.cpp
    ${LIBRAW_DIR}/src/metadata/cr3_parser.cpp
    ${LIBRAW_DIR}/src/metadata/epson.cpp
    ${LIBRAW_DIR}/src/metadata/exif_gps.cpp
    ${LIBRAW_DIR}/src/metadata/fuji.cpp
    ${LIBRAW_DIR}/src/metadata/identify_tools.cpp
    ${LIBRAW_DIR}/src/metadata/identify.cpp
    ${LIBRAW_DIR}/src/metadata/kodak.cpp
    ${LIBRAW_DIR}/src/metadata/leica.cpp
    ${LIBRAW_DIR}/src/metadata/makernotes.cpp
    ${LIBRAW_DIR}/src/metadata/mediumformat.cpp
    ${LIBRAW_DIR}/src/metadata/minolta.cpp
    ${LIBRAW_DIR}/src/metadata/misc_parsers.cpp
    ${LIBRAW_DIR}/src/metadata/nikon.cpp
    ${LIBRAW_DIR}/src/metadata/normalize_model.cpp
    ${LIBRAW_DIR}/src/metadata/olympus.cpp
    ${LIBRAW_DIR}/src/metadata/hasselblad_model.cpp
    ${LIBRAW_DIR}/src/metadata/p1.cpp
    ${LIBRAW_DIR}/src/metadata/pentax.cpp
    ${LIBRAW_DIR}/src/metadata/samsung.cpp
    ${LIBRAW_DIR}/src/metadata/sony.cpp
    ${LIBRAW_DIR}/src/metadata/tiff.cpp
    ${LIBRAW_DIR}/src/postprocessing/aspect_ratio.cpp
    ${LIBRAW_DIR}/src/postprocessing/dcraw_process.cpp
    ${LIBRAW_DIR}/src/postprocessing/mem_image.cpp
    ${LIBRAW_DIR}/src/postprocessing/postprocessing_aux.cpp
    ${LIBRAW_DIR}/src/postprocessing/postprocessing_utils_dcrdefs.cpp
    ${LIBRAW_DIR}/src/postprocessing/postprocessing_utils.cpp
    ${LIBRAW_DIR}/src/preprocessing/ext_preprocess.cpp
    ${LIBRAW_DIR}/src/preprocessing/raw2image.cpp
    ${LIBRAW_DIR}/src/preprocessing/subtract_black.cpp
    ${LIBRAW_DIR}/src/tables/cameralist.cpp
    ${LIBRAW_DIR}/src/tables/colorconst.cpp
    ${LIBRAW_DIR}/src/tables/colordata.cpp
    ${LIBRAW_DIR}/src/tables/wblists.cpp
    ${LIBRAW_DIR}/src/utils/curves.cpp
    ${LIBRAW_DIR}/src/utils/decoder_info.cpp
    ${LIBRAW_DIR}/src/utils/init_close_utils.cpp
    ${LIBRAW_DIR}/src/utils/open.cpp
    ${LIBRAW_DIR}/src/utils/phaseone_processing.cpp
    ${LIBRAW_DIR}/src/utils/read_utils.cpp
    ${LIBRAW_DIR}/src/utils/thumb_utils.cpp
    ${LIBRAW_DIR}/src/utils/utils_dcraw.cpp
    ${LIBRAW_DIR}/src/utils/utils_libraw.cpp
    ${LIBRAW_DIR}/src/write/apply_profile.cpp
    ${LIBRAW_DIR}/src/write/file_write.cpp
    ${LIBRAW_DIR}/src/write/tiff_writer.cpp
    ${LIBRAW_DIR}/src/x3f/x3f_parse_process.cpp
    ${LIBRAW_DIR}/src/x3f/x3f_utils_patched.cpp
)

set(LCMS2_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/lcms2)
set(LCMS2_SOURCES
    cmsalpha.c cmscam02.c cmscgats.c cmscnvrt.c cmserr.c cmsgamma.c cmsgmt.c
    cmshalf.c cmsintrp.c cmsio0.c cmsio1.c cmslut.c cmsmd5.c cmsmtrx.c
    cmsnamed.c cmsopt.c cmspack.c cmspcs.c cmsplugin.c cmsps2.c cmssamp.c
    cmssm.c cmstypes.c cmsvirt.c cmswtpnt.c cmsxform.c)
list(TRANSFORM LCMS2_SOURCES PREPEND "${LCMS2_DIR}/src/")
add_library(lcms2_static STATIC ${LCMS2_SOURCES})
target_include_directories(lcms2_static PUBLIC ${LCMS2_DIR}/include)
target_compile_options(lcms2_static PRIVATE -O3 -w)

add_library(raw_static STATIC ${LIBRAW_SOURCES})
target_include_directories(raw_static PUBLIC ${LIBRAW_DIR})
target_compile_definitions(raw_static PRIVATE
    LIBRAW_NOTHREADS
    NO_JASPER
    USE_LCMS2
    CMS_NO_REGISTER_KEYWORD
    USE_JPEG
    USE_ZLIB
)
target_link_libraries(raw_static PUBLIC ijg_static lcms2_static)
target_compile_options(raw_static PRIVATE -O3 -w -fexceptions)

add_library(lx3mfilm SHARED
    film_engine.cpp
    jni_bridge.cpp
    third_party/smol-cube/smol_cube.cpp
)

target_include_directories(lx3mfilm PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${LIBRAW_DIR}
)

target_compile_definitions(lx3mfilm PRIVATE NO_FLOAT_FROM_CHARS_HERE)
target_compile_options(lx3mfilm PRIVATE -O3 -Wall -Wextra -Wno-unused-parameter -fexceptions)

find_library(log-lib log)
find_library(jnigraphics-lib jnigraphics)
find_library(z-lib z)

target_link_libraries(lx3mfilm
    raw_static
    lcms2_static
    ${jnigraphics-lib}
    ${log-lib}
    ${z-lib}
)
