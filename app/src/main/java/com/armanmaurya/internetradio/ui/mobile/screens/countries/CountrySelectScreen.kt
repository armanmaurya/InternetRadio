package com.armanmaurya.internetradio.ui.mobile.screens.countries

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.core.utils.StateUtils
import com.armanmaurya.internetradio.domain.model.Country
import com.armanmaurya.internetradio.ui.mobile.components.PickerError
import com.armanmaurya.internetradio.ui.mobile.components.PickerList
import com.armanmaurya.internetradio.ui.mobile.components.PickerLoading
import com.armanmaurya.internetradio.ui.mobile.components.PickerRow
import com.armanmaurya.internetradio.ui.mobile.components.PickerScaffold
import com.armanmaurya.internetradio.ui.shared.viewmodels.CountrySelectViewModel
import java.util.Locale

/** Picks a country, then one of its states where it has any. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CountrySelectScreen(
    onCountrySelected: (Country, String?) -> Unit,
    onBackClick: () -> Unit,
    selectedCountryCode: String? = null,
    selectedStateCode: String? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: CountrySelectViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var countryForStates by remember { mutableStateOf<Country?>(null) }
    val context = LocalContext.current

    val query = uiState.searchQuery
    val countries = remember(uiState.countries, query) {
        if (query.isBlank()) uiState.countries
        else uiState.countries.filter {
            it.name.contains(query, ignoreCase = true) || it.isoCode.contains(query, ignoreCase = true)
        }
    }
    val allName = stringResource(R.string.select_country_all)
    val all = remember(uiState.countries, allName) {
        Country(name = allName, isoCode = "", stationCount = uiState.countries.sumOf { it.stationCount })
    }

    PickerScaffold(
        title = stringResource(R.string.select_country_title),
        searchPlaceholder = stringResource(R.string.select_country_search),
        searchQuery = query,
        isSearchActive = uiState.isSearchActive,
        onSearchQueryChange = viewModel::onSearchQueryChange,
        onToggleSearch = viewModel::toggleSearch,
        onBackClick = onBackClick,
        actions = {
            if (!selectedCountryCode.isNullOrBlank()) {
                TextButton(onClick = { onCountrySelected(all, null) }, shapes = ButtonDefaults.shapes()) {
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
                        countries.indexOfFirst { it.isoCode == selectedCountryCode } + 1
                    }
                )
                val count = countries.size + 1
                PickerList(innerPadding, contentPadding, state = listState) {
                    item(key = "all") {
                        PickerRow(
                            title = all.name,
                            selected = selectedCountryCode.isNullOrBlank(),
                            index = 0,
                            count = count,
                            onClick = { onCountrySelected(all, null) }
                        )
                    }
                    itemsIndexed(countries, key = { _, country -> country.isoCode }) { index, country ->
                        val states = remember(country.isoCode) { StateUtils.getStatesForCountry(context, country.isoCode) }
                        val selected = country.isoCode == selectedCountryCode
                        val selectedState = if (selected) states.find { it.code == selectedStateCode } else null
                        PickerRow(
                            title = country.name,
                            selected = selected,
                            index = index + 1,
                            count = count,
                            onClick = {
                                if (states.isEmpty()) onCountrySelected(country, null) else countryForStates = country
                            },
                            modifier = Modifier.animateItem(),
                            supporting = when {
                                selectedState != null -> selectedState.getDisplayName(Locale.getDefault().language)
                                states.isNotEmpty() ->
                                    pluralStringResource(R.plurals.select_country_states_count, states.size, states.size)
                                else -> null
                            },
                            trailing = { CountryCode(country.isoCode, hasStates = states.isNotEmpty()) }
                        )
                    }
                }
            }
        }
    }

    // Kept while the states slide away.
    var shownCountry by remember { mutableStateOf<Country?>(null) }
    LaunchedEffect(countryForStates) { countryForStates?.let { shownCountry = it } }

    AnimatedVisibility(
        visible = countryForStates != null,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        shownCountry?.let { country ->
            StateSelect(
                country = country,
                // Null while another country is selected: then none of these is.
                selectedCode = if (country.isoCode == selectedCountryCode) selectedStateCode.orEmpty() else null,
                onStateSelected = { code ->
                    countryForStates = null
                    onCountrySelected(country, code)
                },
                onBackClick = { countryForStates = null },
                contentPadding = contentPadding
            )
        }
    }
}

@Composable
private fun CountryCode(code: String, hasStates: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(code)
        if (hasStates) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

/** The states of [country]. An empty [selectedCode] means the whole country is selected. */
@Composable
private fun StateSelect(
    country: Country,
    selectedCode: String?,
    onStateSelected: (String?) -> Unit,
    onBackClick: () -> Unit,
    contentPadding: PaddingValues
) {
    BackHandler(onBack = onBackClick)
    val context = LocalContext.current
    val language = Locale.getDefault().language
    var query by remember { mutableStateOf("") }
    var isSearchActive by remember { mutableStateOf(false) }
    val allStates = remember(country.isoCode) { StateUtils.getStatesForCountry(context, country.isoCode) }
    val states = remember(allStates, query) {
        if (query.isBlank()) allStates
        else allStates.filter { it.getDisplayName(language).contains(query, ignoreCase = true) }
    }

    PickerScaffold(
        title = stringResource(R.string.select_country_select_state_in, country.name),
        searchPlaceholder = stringResource(R.string.select_country_search_states),
        searchQuery = query,
        isSearchActive = isSearchActive,
        onSearchQueryChange = { query = it },
        onToggleSearch = {
            isSearchActive = !isSearchActive
            query = ""
        },
        onBackClick = onBackClick,
        modifier = Modifier.fillMaxSize()
    ) { innerPadding ->
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = remember { allStates.indexOfFirst { it.code == selectedCode } + 1 }
        )
        val count = states.size + 1
        PickerList(innerPadding, contentPadding, state = listState) {
            item(key = "all") {
                PickerRow(
                    title = stringResource(R.string.select_country_all_of, country.name),
                    selected = selectedCode == "",
                    index = 0,
                    count = count,
                    onClick = { onStateSelected(null) }
                )
            }
            itemsIndexed(states, key = { _, state -> state.code }) { index, state ->
                PickerRow(
                    title = state.getDisplayName(language),
                    selected = state.code == selectedCode,
                    index = index + 1,
                    count = count,
                    onClick = { onStateSelected(state.code) },
                    modifier = Modifier.animateItem(),
                    trailing = { Text(state.code) }
                )
            }
        }
    }
}
