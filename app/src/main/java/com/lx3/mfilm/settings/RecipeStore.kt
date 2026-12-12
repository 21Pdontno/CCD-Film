package com.lx3.mfilm.settings

import android.content.Context
import com.google.gson.Gson
import com.lx3.mfilm.model.DevelopSettings
import java.util.UUID

data class FilmRecipe(val id: String, val name: String, val settings: DevelopSettings, val cube: String? = null, val filmName:String? = null)

class RecipeStore(context: Context) {
    private val prefs = context.getSharedPreferences("film_recipes_v1",Context.MODE_PRIVATE)
    private val gson = Gson()
    fun list(): List<FilmRecipe> = prefs.all.values.filterIsInstance<String>().mapNotNull {
        runCatching { gson.fromJson(it,FilmRecipe::class.java) }.getOrNull()
    }.sortedBy { it.name }
    private fun checked(name: String, id: String?): String {
        val text=name.trim()
        require(text.length in 1..40) { "请输入 1–40 字的配方名" }
        require(list().none { it.id!=id && it.name.equals(text,true) }) { "已有同名配方" }
        return text
    }
    private fun persist(recipe: FilmRecipe) {
        check(prefs.edit().putString(recipe.id,gson.toJson(recipe)).commit()) { "配方保存失败" }
    }
    fun save(name:String,settings:DevelopSettings,cube:String?,filmName:String?=null) =
        persist(FilmRecipe(UUID.randomUUID().toString(),checked(name,null),settings,cube,filmName))
    fun rename(id:String,name:String) = persist(list().first { it.id==id }.copy(name=checked(name,id)))
}
