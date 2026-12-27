package com.armanmaurya.internetradio.ui.mobile.screens.languages

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.domain.model.Language
import com.armanmaurya.internetradio.ui.mobile.components.PickerError
import com.armanmaurya.internetradio.ui.mobile.components.PickerList
import com.armanmaurya.internetradio.ui.mobile.components.PickerLoading
import com.armanmaurya.internetradio.ui.mobile.components.PickerRow
import com.armanmaurya.internetradio.ui.mobile.components.PickerScaffold
import com.armanmaurya.internetradio.ui.shared.viewmodels.LanguageSelectViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LanguageSelectScreen(
    onLanguageSelected: (Language) -> Unit,
    onBackClick: () -> Unit,
    selectedLanguage: String? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: LanguageSelectViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val query = uiState.searchQuery
    val languages = remember(uiState.languages, query) {
        if (query.isBlank()) uiState.languages
        else uiState.languages.filter { it.name.contains(query, ignoreCase = true) }
    }
    val all = Language(name = stringResource(R.string.select_language_all), isoCode = "", stationCount = 0)

    PickerScaffold(
        title = stringResource(R.string.select_language_title),
        searchPlaceholder = stringResource(R.string.select_language_search),
        searchQuery = query,
        isSearchActive = uiState.isSearchActive,
        onSearchQueryChange = viewModel::onSearchQueryChange,
        onToggleSearch = viewModel::toggleSearch,
        onBackClick = onBackClick,
        actions = {
            if (!selectedLanguage.isNullOrBlank()) {
                TextButton(onClick = { onLanguageSelected(all) }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.general_clear))
                }
            }
        }
    ) { innerPadding ->
        when {
            uiState.isLoading -> PickerLoading()
            uiState.error != null -> PickerError(uiState.error)
            else -> {
                val listState = rememberLazyListState(
                    initialFirstVisibleItemIndex = remember {
                        if (selectedLanguage.isNullOrBlank()) 0
                        else languages.indexOfFirst { it.isoCode == selectedLanguage } + 1
                    }
                )
                val count = languages.size + 1
                PickerList(innerPadding, contentPadding, state = listState) {
                    item(key = "all_languages") {
                        PickerRow(
                            title = all.name,
                            selected = selectedLanguage.isNullOrBlank(),
                            index = 0,
                            count = count,
                            onClick = { onLanguageSelected(all) }
                        )
                    }
                    itemsIndexed(languages, key = { _, language -> language.name }) { index, language ->
                        val code = language.isoCode?.takeIf { it.isNotBlank() }
                        PickerRow(
                            title = language.name,
                            selected = code != null && code == selectedLanguage,
                            index = index + 1,
                            count = count,
                            onClick = { onLanguageSelected(language) },
                            modifier = Modifier.animateItem(),
                            trailing = code?.let { { Text(it.uppercase()) } }
                        )
                    }
                }
            }
        }
    }
}
