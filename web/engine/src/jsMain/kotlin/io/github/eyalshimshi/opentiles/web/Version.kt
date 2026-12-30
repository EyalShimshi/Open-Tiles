package io.github.eyalshimshi.opentiles.web

import io.github.eyalshimshi.opentiles.analysis.ChartGenerator
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport

/** The version of the charts this engine makes (the app's ChartGenerator.VERSION). */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun chartVersion(): Int = ChartGenerator.VERSION