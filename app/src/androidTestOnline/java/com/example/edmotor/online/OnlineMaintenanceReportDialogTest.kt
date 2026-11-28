package com.example.edmotor.online

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.edmotor.model.AppointmentServiceType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnlineMaintenanceReportDialogTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aDirectRepairSavesItsServiceAndSummaryWithoutAMileageRequirement() {
        var submitted: List<Any?>? = null
        compose.setContent {
            MaterialTheme {
                OnlineMaintenanceReportDialog(
                    vehicleLabel = "Toyota Corolla · 2019",
                    initialServiceType = null,
                    saving = false,
                    message = null,
                    onDismiss = {},
                    onSave = { type, summary, km, oil, belt -> submitted = listOf(type, summary, km, oil, belt) }
                )
            }
        }

        compose.onNodeWithText("Guardar informe").assertIsNotEnabled()
        compose.onNodeWithText("Mantenimiento preventivo").performClick()
        compose.onNodeWithText("Frenos").performClick()
        fill("Informe del trabajo", "Cambio de pastillas delanteras")
        compose.onNodeWithText("Guardar informe").assertIsEnabled().performClick()

        compose.runOnIdle {
            assertEquals(listOf("Frenos", "Cambio de pastillas delanteras", null, null, null), submitted)
        }
    }

    @Test
    fun aDirectTimingBeltServiceRequiresAnIntervalAboveTheCurrentMileage() {
        var submitted: List<Any?>? = null
        compose.setContent {
            MaterialTheme {
                OnlineMaintenanceReportDialog(
                    vehicleLabel = "Toyota Corolla · 2019",
                    initialServiceType = null,
                    saving = false,
                    message = null,
                    onDismiss = {},
                    onSave = { type, summary, km, oil, belt -> submitted = listOf(type, summary, km, oil, belt) }
                )
            }
        }

        compose.onNodeWithText("Mantenimiento preventivo").performClick()
        compose.onNodeWithText(AppointmentServiceType.TIMING_BELT_CHANGE).performClick()
        fill("Informe del trabajo", "Kit instalado")
        fill("Kilometraje actual", "90000")
        compose.onNodeWithText("Guardar informe").assertIsNotEnabled()
        fill("Próximo cambio de correa (km)", "90000")
        compose.onNodeWithText("Guardar informe").assertIsNotEnabled()
        fill("Próximo cambio de correa (km)", "150000")
        compose.onNodeWithText("Guardar informe").assertIsEnabled().performClick()

        compose.runOnIdle {
            assertEquals(listOf(AppointmentServiceType.TIMING_BELT_CHANGE, "Kit instalado", 90000, null, 150000), submitted)
        }
    }

    private fun fill(label: String, value: String) {
        compose.onNode(hasSetTextAction() and hasText(label)).performScrollTo().performTextReplacement(value)
    }
}
