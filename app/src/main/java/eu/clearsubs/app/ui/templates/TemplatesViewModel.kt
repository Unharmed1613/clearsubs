package eu.clearsubs.app.ui.templates

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eu.clearsubs.app.data.Templates
import eu.clearsubs.app.ui.templateNameRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TemplatesState(val query: String = "", val groups: List<TemplateGroup> = emptyList())

class TemplatesViewModel(application: Application) : AndroidViewModel(application) {
    private val templates = MutableStateFlow<Templates?>(null)
    private val query = MutableStateFlow("")

    val state: StateFlow<TemplatesState> = combine(templates, query) { all, q ->
        val res = getApplication<Application>().resources
        val groups = all?.let {
            templateGroups(it, { key -> templateNameRes(key)?.let(res::getString) }, q, res.configuration.locales[0])
        }.orEmpty()
        TemplatesState(q, groups)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TemplatesState())

    val currentQuery: StateFlow<String> = query.asStateFlow()

    init {
        viewModelScope.launch {
            templates.value = withContext(Dispatchers.IO) {
                Templates.parse(getApplication<Application>().assets.open(Templates.ASSET_NAME))
            }
        }
    }

    fun setQuery(text: String) {
        query.value = text
    }
}
