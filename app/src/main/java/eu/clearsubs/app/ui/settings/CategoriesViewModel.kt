package eu.clearsubs.app.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eu.clearsubs.app.data.Category
import eu.clearsubs.app.data.StandardCategories
import eu.clearsubs.app.data.SubsDb
import eu.clearsubs.app.data.SubsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A category with how many Subs (running and archived) are in it. */
data class CategoryRow(val category: Category, val subCount: Int) {
    /** "Other" takes the Subs of deleted categories, so it stays visible. */
    val canHide: Boolean get() = category.isStandard && category.key != StandardCategories.OTHER
}

data class CategoriesState(val loaded: Boolean = false, val rows: List<CategoryRow> = emptyList())

/**
 * Standard categories first in their fixed order, then custom ones by name.
 * [nameOf] gives the display name, used to sort the custom ones.
 */
fun categoryRows(categories: List<Category>, subCategoryIds: List<Long>, nameOf: (Category) -> String): List<CategoryRow> {
    val counts = subCategoryIds.groupingBy { it }.eachCount()
    val order = StandardCategories.keys.withIndex().associate { (i, key) -> key to i }
    return categories
        .sortedWith(
            compareBy<Category> { it.key?.let(order::get) ?: Int.MAX_VALUE }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { nameOf(it) },
        )
        .map { CategoryRow(it, counts[it.id] ?: 0) }
}

class CategoriesViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SubsRepository(SubsDb.shared(application))

    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    val state: StateFlow<CategoriesState> = combine(repository.categories, repository.subs) { categories, subs ->
        CategoriesState(true, categoryRows(categories, subs.map { it.categoryId }) { it.name ?: it.key.orEmpty() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoriesState())

    fun add(name: String) = change { repository.addCategory(name) }

    fun rename(id: Long, name: String) = change { repository.renameCategory(id, name) }

    fun setHidden(id: Long, hidden: Boolean) = change { repository.setCategoryHidden(id, hidden) }

    fun delete(id: Long) = change { repository.deleteCategory(id) }

    fun failureShown() {
        _failed.value = false
    }

    private fun change(block: suspend () -> Unit) {
        viewModelScope.launch { runCatching { block() }.onFailure { _failed.value = true } }
    }
}
