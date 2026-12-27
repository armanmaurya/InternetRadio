package com.armanmaurya.internetradio.ui.tv.screens.countries

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.armanmaurya.internetradio.R
import com.armanmaurya.internetradio.core.utils.StateUtils
import com.armanmaurya.internetradio.domain.model.Country
import com.armanmaurya.internetradio.ui.shared.viewmodels.CountrySelectViewModel
import java.util.Locale

/** Picks a country, then one of its states where it has any. */
@Composable
fun CountrySelectScreen(
    selectedCountryCode: String?,
    selectedStateCode: String?,
    onCountrySelected: (Country, String?) -> Unit,
    onBackClick: () -> Unit,
    viewModel: CountrySelectViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val countriesState = rememberLazyGridState()
    var countryForStates by remember { mutableStateOf<Country?>(null) }
    // Where focus goes when the states close.
    var lastOpened by remember { mutableStateOf<Country?>(null) }

    val shown = countryForStates
    when {
        uiState.isLoading -> Page(stringResource(R.string.select_country_title)) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                androidx.compose.material3.CircularProgressIndicator()
            }
        }
        uiState.error != null -> Page(stringResource(R.string.select_country_title)) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = uiState.error ?: stringResource(R.string.error_unknown))
            }
        }
        shown != null -> StateGrid(
            country = shown,
            // Null while another country is selected: then none of these is.
            selectedCode = if (shown.isoCode == selectedCountryCode) selectedStateCode.orEmpty() else null,
            onStateSelected = { onCountrySelected(shown, it) },
            onBack = { countryForStates = null }
        )
        else -> CountryGrid(
            countries = uiState.countries,
            selectedCountryCode = selectedCountryCode.orEmpty(),
            selectedStateCode = selectedStateCode,
            gridState = countriesState,
            focusOn = lastOpened,
            onSelect = { onCountrySelected(it, null) },
            onOpenStates = {
                lastOpened = it
                countryForStates = it
            }
        )
    }
}

@Composable
private fun CountryGrid(
    countries: List<Country>,
    selectedCountryCode: String,
    selectedStateCode: String?,
    gridState: LazyGridState,
    focusOn: Country?,
    onSelect: (Country) -> Unit,
    onOpenStates: (Country) -> Unit
) {
    val context = LocalContext.current
    val all = Country(
        name = stringResource(R.string.select_country_all),
        isoCode = "",
        stationCount = countries.sumOf { it.stationCount }
    )
    val focus = rememberFocusOnOpen(enabled = focusOn != null)

    Page(stringResource(R.string.select_country_title)) {
        PickerGrid(gridState) {
            itemsIndexed(listOf(all) + countries, key = { _, country -> country.isoCode }) { _, country ->
                val states = remember(country.isoCode) { StateUtils.getStatesForCountry(context, country.isoCode) }
                val selected = country.isoCode == selectedCountryCode
                val selectedState = if (selected) states.find { it.code == selectedStateCode } else null
                PickerCard(
                    title = country.name,
                    selected = selected,
                    onClick = { if (states.isEmpty()) onSelect(country) else onOpenStates(country) },
                    modifier = if (country.isoCode == focusOn?.isoCode) Modifier.focusRequester(focus) else Modifier,
                    supporting = when {
                        selectedState != null -> selectedState.getDisplayName(Locale.getDefault().language)
                        states.isNotEmpty() ->
                            pluralStringResource(R.plurals.select_country_states_count, states.size, states.size)
                        else -> null
                    },
                    // Countries without states are as tall as the rest of their row.
                    minHeight = 72.dp
                )
            }
        }
    }
}

/** The states of [country]. An empty [selectedCode] means the whole country is selected. */
@Composable
private fun StateGrid(
    country: Country,
    selectedCode: String?,
    onStateSelected: (String?) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val language = Locale.getDefault().language
    val states = remember(country.isoCode) { StateUtils.getStatesForCountry(context, country.isoCode) }
    // The first card is the whole country.
    val start = remember { states.indexOfFirst { it.code == selectedCode } + 1 }
    val focus = rememberFocusOnOpen()

    Page(stringResource(R.string.select_country_select_state_in, country.name)) {
        PickerGrid(rememberLazyGridState(initialFirstVisibleItemIndex = start)) {
            item(key = "all") {
                PickerCard(
                    title = stringResource(R.string.select_country_all_of, country.name),
                    selected = selectedCode == "",
                    onClick = { onStateSelected(null) },
                    modifier = if (start == 0) Modifier.focusRequester(focus) else Modifier
                )
            }
            itemsIndexed(states, key = { _, state -> state.code }) { index, state ->
                PickerCard(
                    title = state.getDisplayName(language),
                    selected = state.code == selectedCode,
                    onClick = { onStateSelected(state.code) },
                    modifier = if (start == index + 1) Modifier.focusRequester(focus) else Modifier
                )
            }
        }
    }
}

/** Focuses the card it is given to once, when the grid opens: the card pressed before is gone by then. */
@Composable
private fun rememberFocusOnOpen(enabled: Boolean = true): FocusRequester {
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!enabled) return@LaunchedEffect
        // The grid adds its cards while it is laid out.
        withFrameNanos {}
        try {
            requester.requestFocus()
        } catch (_: Exception) {
        }
    }
    return requester
}

@Composable
private fun Page(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(top = 24.dp, end = 24.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(bottom = 16.dp)
        )
        content()
    }
}

@Composable
private fun PickerGrid(
    state: LazyGridState,
    content: LazyGridScope.() -> Unit
) {
    LazyVerticalGrid(
        state = state,
        columns = GridCells.Fixed(3),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize(),
        content = content
    )
}

@Composable
private fun PickerCard(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    /** The default leaves room for the check, so selecting a card does not make it taller. */
    minHeight: Dp = 56.dp
) {
    Surface(
        onClick = onClick,
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            focusedContainerColor = MaterialTheme.colorScheme.inverseSurface,
            pressedContainerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            focusedContentColor = MaterialTheme.colorScheme.inverseOnSurface
        ),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(8.dp)),
        modifier = modifier.fillMaxWidth().semantics { this.selected = selected }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .padding(horizontal = 16.dp, vertical = if (supporting == null) 16.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                if (supporting != null) Text(text = supporting, style = MaterialTheme.typography.bodySmall)
            }
            if (selected) Icon(imageVector = Icons.Default.Check, contentDescription = null)
        }
    }
}
