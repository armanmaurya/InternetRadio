package com.armanmaurya.internetradio.ui.tv.screens.countries

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.armanmaurya.internetradio.domain.repository.StationRepository
import com.armanmaurya.internetradio.ui.shared.theme.TvInternetRadioTheme
import com.armanmaurya.internetradio.ui.shared.viewmodels.CountrySelectViewModel
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television")
class TvCountrySelectScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val repository = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(StationRepository::class.java)) { _, method, _ ->
        error("${method.name} isn't expected here")
    } as StationRepository

    private val picked = mutableListOf<Pair<String, String?>>()

    /** With something focusable before the screen, like the drawer in the app. */
    private fun show(country: String?, state: String?) {
        val viewModel = CountrySelectViewModel(repository)
        compose.setContent {
            TvInternetRadioTheme {
                Row {
                    Surface(onClick = {}) { Text("Drawer") }
                    Box {
                        CountrySelectScreen(
                            selectedCountryCode = country,
                            selectedStateCode = state,
                            onCountrySelected = { selected, code -> picked += selected.isoCode to code },
                            onBackClick = {},
                            viewModel = viewModel
                        )
                    }
                }
            }
        }
    }

    private fun card(text: String) = compose.onNode(hasClickAction() and hasText(text))

    private fun scrollTo(text: String) = compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))

    private fun press(text: String) {
        card(text).requestFocus()
        card(text).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    @Test
    fun `the states open on the selected one, and Back returns to the country`() {
        show("IN", "IN-MH")
        card("All Countries").assertIsNotSelected().assertIsNotFocused()
        scrollTo("India")
        card("India").assertIsSelected()
        compose.onNodeWithText("Maharashtra", substring = true).assertIsDisplayed()

        press("India")
        compose.onNodeWithText("Select State in India").assertIsDisplayed()
        card("Maharashtra").assertIsDisplayed().assertIsSelected().assertIsFocused()
        assertTrue(picked.isEmpty())

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("Select Country").assertIsDisplayed()
        card("India").assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun `a state is picked together with its country`() {
        show("IN", "IN-MH")
        scrollTo("India")
        press("India")
        press("Manipur")
        assertEquals(listOf<Pair<String, String?>>("IN" to "IN-MN"), picked)
    }

    @Test
    fun `without a state, the whole country is selected and focused`() {
        show("IN", null)
        scrollTo("India")
        press("India")
        card("All of India").assertIsSelected().assertIsFocused()
        press("All of India")
        assertEquals(listOf<Pair<String, String?>>("IN" to null), picked)
    }

    @Test
    fun `another country's states start at the top with none selected`() {
        show("IT", "IT-25")
        scrollTo("India")
        press("India")
        card("All of India").assertIsNotSelected().assertIsFocused()
    }

    @Test
    fun `a country without states is picked straight away`() {
        show("IN", "IN-MH")
        press("All Countries")
        scrollTo("Antarctica")
        press("Antarctica")
        assertEquals(listOf<Pair<String, String?>>("" to null, "AQ" to null), picked)
    }
}
