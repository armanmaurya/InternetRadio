package com.armanmaurya.internetradio.ui.mobile.screens.pickers

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.armanmaurya.internetradio.domain.model.Tag
import com.armanmaurya.internetradio.domain.repository.StationRepository
import com.armanmaurya.internetradio.ui.mobile.screens.countries.CountrySelectScreen
import com.armanmaurya.internetradio.ui.mobile.screens.tags.TagSelectScreen
import com.armanmaurya.internetradio.ui.shared.viewmodels.CountrySelectViewModel
import com.armanmaurya.internetradio.ui.shared.viewmodels.TagSelectViewModel
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp")
class PickerScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private val unused = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(StationRepository::class.java)) { _, method, _ ->
        error("${method.name} isn't expected here")
    } as StationRepository

    private val repository = object : StationRepository by unused {
        override suspend fun getTags(filter: String?, prioritizeLocal: Boolean) =
            Result.success(listOf(Tag("jazz", 10), Tag("news", 20), Tag("rock", 30)))
    }

    private val picked = mutableListOf<Pair<String, String?>>()

    private fun showCountries(country: String?, state: String?) {
        val viewModel = CountrySelectViewModel(repository)
        compose.setContent {
            MaterialTheme {
                CountrySelectScreen(
                    onCountrySelected = { selected, code -> picked += selected.isoCode to code },
                    onBackClick = {},
                    selectedCountryCode = country,
                    selectedStateCode = state,
                    viewModel = viewModel
                )
            }
        }
    }

    @Test
    fun `the selected state is named under its country and selected in its list`() {
        showCountries("IN", "IN-MH")
        compose.onNodeWithText("India").assertIsSelected().assertIsDisplayed()
        compose.onNodeWithText("Maharashtra").assertIsDisplayed()

        compose.onNodeWithText("India").performClick()
        compose.onNodeWithText("Select State in India").assertIsDisplayed()
        compose.onNode(hasText("Maharashtra") and hasText("India").not()).assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("Manipur").assertIsDisplayed().assertIsNotSelected().performClick()
        assertEquals(listOf<Pair<String, String?>>("IN" to "IN-MN"), picked)
    }

    @Test
    fun `without a state, the whole country is selected`() {
        showCountries("IN", null)
        compose.onNodeWithText("India").performClick()
        compose.onNodeWithText("All of India").assertIsSelected()
    }

    @Test
    fun `nothing is selected among the states of another country`() {
        showCountries("IT", "IT-25")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("India"))
        compose.onNodeWithText("India").performClick()
        compose.onNodeWithText("All of India").assertIsNotSelected()
    }

    @Test
    fun `tags toggle, and leaving with changes asks first`() {
        val viewModel = TagSelectViewModel(repository)
        var left = 0
        compose.setContent {
            MaterialTheme {
                TagSelectScreen(setOf("jazz"), onTagsSelected = {}, onBackClick = { left++ }, viewModel = viewModel)
            }
        }
        compose.onNode(hasText("jazz") and isToggleable()).assertIsOn()
        compose.onNode(hasText("rock") and isToggleable()).assertIsOff().performClick()
        assertEquals(setOf("jazz", "rock"), viewModel.uiState.value.selectedTags)

        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Discard changes?").assertIsDisplayed()
        assertEquals(0, left)
        compose.onNodeWithText("Discard").performClick()
        compose.waitForIdle()
        assertEquals(1, left)
    }

    @Test
    fun `back closes the search first`() {
        showCountries(null, null)
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithText("Search country").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Select Country").assertIsDisplayed()
    }
}
