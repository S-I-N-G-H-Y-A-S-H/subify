package com.capstone.smartsubscriptiontracker.data

import android.content.Context
import org.json.JSONObject

data class CatalogueCategory(val id: String, val name: String)

data class CatalogueService(
    val id: String,
    val name: String,
    val category: String,
    val domain: String,
    val description: String,
)

class Catalogue(
    val categories: List<CatalogueCategory>,
    val services: List<CatalogueService>,
) {
    fun categoryName(id: String): String =
        categories.firstOrNull { it.id == id }?.name ?: id

    /** Services in the user's interest categories first, then the rest alphabetically. */
    fun recommended(interests: List<String>): List<CatalogueService> =
        services.filter { it.category in interests }

    fun others(interests: List<String>): List<CatalogueService> =
        services.filter { it.category !in interests }.sortedBy { it.name.lowercase() }

    fun alphabetical(): List<CatalogueService> =
        services.sortedBy { it.name.lowercase() }

    fun search(query: String): List<CatalogueService> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return alphabetical()
        return services.filter {
            it.name.lowercase().contains(q) ||
                    categoryName(it.category).lowercase().contains(q)
        }.sortedBy { it.name.lowercase() }
    }
}

object CatalogueRepository {
    @Volatile private var cached: Catalogue? = null

    fun get(context: Context): Catalogue =
        cached ?: synchronized(this) {
            cached ?: load(context.applicationContext).also { cached = it }
        }

    private fun load(context: Context): Catalogue {
        val text = context.assets.open("catalogue.json")
            .bufferedReader().use { it.readText() }
        val root = JSONObject(text)

        val cats = root.getJSONArray("categories")
        val categories = List(cats.length()) {
            val o = cats.getJSONObject(it)
            CatalogueCategory(o.getString("id"), o.getString("name"))
        }

        val svc = root.getJSONArray("services")
        val services = List(svc.length()) {
            val o = svc.getJSONObject(it)
            CatalogueService(
                id = o.getString("id"),
                name = o.getString("name"),
                category = o.getString("category"),
                domain = o.getString("domain"),
                description = o.getString("description"),
            )
        }
        return Catalogue(categories, services)
    }
}