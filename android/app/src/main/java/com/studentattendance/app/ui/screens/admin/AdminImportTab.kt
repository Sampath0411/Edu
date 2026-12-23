package com.studentattendance.app.ui.screens.admin

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studentattendance.app.data.ImportFailed
import com.studentattendance.app.data.ImportRowPayload
import com.studentattendance.app.data.Section
import com.studentattendance.app.data.TempCredentials
import com.studentattendance.app.export.shareFile
import com.studentattendance.app.export.templateCsv
import com.studentattendance.app.ui.AppUiState
import com.studentattendance.app.ui.AppViewModel
import com.studentattendance.app.ui.components.AppButton
import com.studentattendance.app.ui.components.AppCard
import com.studentattendance.app.ui.components.ButtonSize
import com.studentattendance.app.ui.components.ButtonVariant
import com.studentattendance.app.ui.components.DividerLine
import com.studentattendance.app.ui.components.Notice
import com.studentattendance.app.ui.components.SectionTitle
import com.studentattendance.app.ui.theme.AppTheme
import com.studentattendance.app.ui.theme.BodyFont
import com.studentattendance.app.ui.theme.DisplayFont
import com.studentattendance.app.ui.theme.MonoFont
import com.studentattendance.app.util.PreviewImportRow
import com.studentattendance.app.util.errorMessage
import com.studentattendance.app.util.parseStudentSheet
import com.studentattendance.app.util.previewImportRows
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_IMPORT_ROWS = 200
private const val MAX_IMPORT_BYTES = 12 * 1024 * 1024

private val PreviewRowsSaver = listSaver<List<PreviewImportRow>, String>(
    save = { rows ->
        rows.flatMap { listOf(it.row.toString(), it.regNo, it.fullName, it.contactEmail, it.error.orEmpty()) }
    },
    restore = { flat ->
        flat.chunked(5).mapNotNull { parts ->
            if (parts.size < 5) null
            else PreviewImportRow(
                row = parts[0].toIntOrNull() ?: 0,
                regNo = parts[1],
                fullName = parts[2],
                contactEmail = parts[3],
                error = parts[4].ifEmpty { null },
            )
        }
    },
)

private data class ImportOutcome(
    val sectionName: String,
    val created: List<TempCredentials>,
    val failed: List<ImportFailed>,
)

private val ImportOutcomeSaver = listSaver<ImportOutcome?, String>(
    save = { outcome ->
        if (outcome == null) {
            emptyList()
        } else {
            val out = ArrayList<String>()
            out.add(outcome.sectionName)
            out.add(outcome.created.size.toString())
            outcome.created.forEach {
                out.add(it.regNo)
                out.add(it.fullName)
                out.add(it.tempPassword)
            }
            out.add(outcome.failed.size.toString())
            outcome.failed.forEach {
                out.add(it.regNo)
                out.add(it.fullName)
                out.add(it.error)
            }
            out
        }
    },
    restore = { parts ->
        if (parts.size < 2) return@listSaver null
        var i = 0
        val sectionName = parts[i++]
        val createdCount = parts.getOrNull(i++)?.toIntOrNull() ?: 0
        val created = ArrayList<TempCredentials>(createdCount)
        repeat(createdCount) {
            val regNo = parts.getOrNull(i++) ?: ""
            val fullName = parts.getOrNull(i++) ?: ""
            val tempPassword = parts.getOrNull(i++) ?: ""
            created.add(TempCredentials(regNo, fullName, tempPassword))
        }
        val failedCount = parts.getOrNull(i++)?.toIntOrNull() ?: 0
        val failed = ArrayList<ImportFailed>(failedCount)
        repeat(failedCount) {
            val regNo = parts.getOrNull(i++) ?: ""
            val fullName = parts.getOrNull(i++) ?: ""
            val error = parts.getOrNull(i++) ?: ""
            failed.add(ImportFailed(regNo, fullName, error))
        }
        ImportOutcome(sectionName, created, failed)
    },
)

// --- Import tab -------------------------------------------------------------

private fun fileNameFor(context: Context, uri: Uri): String {
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) {
                    val name = cursor.getString(index)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
    } catch (_: Throwable) {
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "students.csv"
}

@Composable
internal fun AdminImportTab(
    vm: AppViewModel,
    state: AppUiState,
    section: Section,
    context: Context,
    onIssued: (List<TempCredentials>) -> Unit,
) {
    val c = AppTheme.colors
    val scope = rememberCoroutineScope()

    var fileName by rememberSaveable { mutableStateOf<String?>(null) }
    var preview by rememberSaveable(stateSaver = PreviewRowsSaver) { mutableStateOf<List<PreviewImportRow>>(emptyList()) }
    var truncated by rememberSaveable { mutableStateOf(false) }
    var fileError by rememberSaveable { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var outcome by rememberSaveable(stateSaver = ImportOutcomeSaver) { mutableStateOf<ImportOutcome?>(null) }

    val readyRows = remember(preview) { preview.filter { it.error == null } }
    val invalidRows = remember(preview) { preview.filter { it.error != null } }

    fun handlePickedUri(uri: Uri?) {
        if (uri == null) return
        if (reading) return
        fileError = null
        outcome = null
        reading = true
        scope.launch {
            try {
                val name = withContext(Dispatchers.IO) { fileNameFor(context, uri) }
                val parsed = withContext(Dispatchers.IO) {
                    val declaredLength = try {
                        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        null
                    }
                    if (declaredLength != null && declaredLength > MAX_IMPORT_BYTES) {
                        throw Exception("That file is too large to import.")
                    }
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: throw Exception("That file could not be read. Use a .csv or .xlsx file.")
                    val bytes = stream.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(64 * 1024)
                        var total = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_IMPORT_BYTES) throw Exception("That file is too large to import.")
                            out.write(buffer, 0, read)
                        }
                        out.toByteArray()
                    }
                    parseStudentSheet(name, bytes, MAX_IMPORT_ROWS)
                }
                if (parsed.rows.isEmpty()) {
                    preview = emptyList()
                    truncated = false
                    fileName = null
                    fileError = "No student rows were found in that file. The first row can be a header: reg_no, full_name, contact_email."
                } else {
                    preview = previewImportRows(parsed.rows)
                    truncated = parsed.truncated
                    fileName = name
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                preview = emptyList()
                truncated = false
                fileName = null
                fileError = errorMessage(e, "That file could not be read. Use a .csv or .xlsx file.")
            } finally {
                reading = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        handlePickedUri(uri)
    }

    fun clearFile() {
        preview = emptyList()
        fileName = null
        truncated = false
        fileError = null
    }

    fun runImport() {
        if (importing || reading || readyRows.isEmpty()) return
        importing = true
        scope.launch {
            try {
                val payload = readyRows.map {
                    ImportRowPayload(
                        regNo = it.regNo,
                        fullName = it.fullName,
                        contactEmail = it.contactEmail.ifEmpty { null },
                    )
                }
                val result = withContext(Dispatchers.IO) { vm.api.importStudents(section.id, payload) }
                val localFailed = invalidRows.map {
                    ImportFailed(
                        regNo = it.regNo.ifEmpty { "Row ${it.row}" },
                        fullName = it.fullName,
                        error = "Row ${it.row}: ${it.error ?: "Invalid row."}",
                    )
                }
                val merged = ImportOutcome(
                    sectionName = result.section.name.ifEmpty { section.name },
                    created = result.created.map { TempCredentials(it.regNo, it.fullName, it.tempPassword) },
                    failed = localFailed + result.failed,
                )
                outcome = merged
                preview = emptyList()
                fileName = null
                truncated = false
                if (merged.created.isNotEmpty()) onIssued(merged.created)
                vm.bumpDataVersion()
                if (merged.created.isNotEmpty()) {
                    vm.toast(
                        "Imported ${merged.created.size} ${if (merged.created.size == 1) "student" else "students"} into ${merged.sectionName}." +
                            if (merged.failed.isNotEmpty()) " ${merged.failed.size} skipped." else "",
                    )
                } else {
                    vm.toast("No students were imported. Check the skipped rows below.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "The import could not be completed."))
            } finally {
                importing = false
            }
        }
    }

    fun shareTemplate() {
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) { templateCsv(context) }
                shareFile(context, file, "text/csv")
                vm.toast("Template CSV is ready to share.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                vm.toast(errorMessage(e, "Could not create the template."))
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
            SectionTitle(
                title = "Import students into ${section.name}",
                subtitle = "Upload a CSV or Excel sheet with register number, full name and an optional contact email. Up to 200 students at a time.",
                action = {
                    AppButton(
                        text = "Template CSV",
                        onClick = { shareTemplate() },
                        variant = ButtonVariant.SECONDARY,
                        size = ButtonSize.SM,
                        icon = Icons.Outlined.Download,
                    )
                },
            )
            Surface(
                onClick = {
                    if (!reading) {
                        try {
                            picker.launch(arrayOf("*/*"))
                        } catch (_: Throwable) {
                        }
                    }
                },
                enabled = !reading,
                shape = RoundedCornerShape(16.dp),
                color = c.surface2,
                border = BorderStroke(1.dp, c.line),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.size(48.dp).background(c.accentSoft, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Upload, contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (reading) "Reading the sheet…" else "Choose a CSV or Excel file",
                        fontFamily = BodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        color = c.ink,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Columns: reg_no, full_name, contact_email (optional). Headers like “Register No”, “Name” and “Email” also work.",
                        fontFamily = BodyFont,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = c.muted,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
            if (fileError != null) {
                Spacer(Modifier.height(12.dp))
                Notice(fileError ?: "", tone = "danger")
            }
        }

        if (preview.isNotEmpty()) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Description, contentDescription = null, tint = c.accent, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                fileName ?: "Selected sheet",
                                fontFamily = BodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${preview.size} ${if (preview.size == 1) "row" else "rows"} found · ${readyRows.size} ready" +
                                if (invalidRows.isNotEmpty()) " · ${invalidRows.size} need fixing" else "" +
                                if (truncated) " · only the first $MAX_IMPORT_ROWS rows will be imported" else "",
                            fontFamily = BodyFont,
                            fontSize = 12.sp,
                            color = c.muted,
                        )
                    }
                    AppButton(
                        text = "Remove file",
                        onClick = { clearFile() },
                        variant = ButtonVariant.GHOST,
                        size = ButtonSize.SM,
                        enabled = !importing,
                    )
                }
                if (invalidRows.isNotEmpty()) {
                    DividerLine()
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Notice(
                            "Rows with problems are skipped and listed after the import. Fix them in the sheet and import again, or import the ${readyRows.size} ready ${if (readyRows.size == 1) "row" else "rows"} now.",
                            tone = "warning",
                        )
                    }
                }
                DividerLine()
                preview.forEachIndexed { index, row ->
                    if (index > 0) DividerLine()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (row.error != null) c.dangerSoft.copy(alpha = 0.35f) else Color.Transparent)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "#${row.row}",
                                fontFamily = MonoFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = c.muted,
                                modifier = Modifier.width(40.dp),
                            )
                            Text(
                                row.regNo.ifEmpty { "—" },
                                fontFamily = MonoFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = c.ink,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                row.fullName.ifEmpty { "—" },
                                fontFamily = BodyFont,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(40.dp))
                            if (!row.contactEmail.isNullOrBlank()) {
                                Text(
                                    row.contactEmail ?: "",
                                    fontFamily = BodyFont,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = c.ink2,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Text("No email", fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 16.sp, color = c.muted, modifier = Modifier.weight(1f))
                            }
                            if (row.error != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Close, contentDescription = null, tint = c.danger, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        row.error ?: "",
                                        fontFamily = BodyFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = c.danger,
                                    )
                                }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = c.safe, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Ready", fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, color = c.safe)
                                }
                            }
                        }
                    }
                }
                DividerLine()
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Outlined.Key, contentDescription = null, tint = c.accent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Each new student gets a random temporary password. Passwords are shown once after the import and must be changed at first sign-in.",
                            fontFamily = BodyFont,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = c.muted,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    AppButton(
                        text = "Import ${readyRows.size} ${if (readyRows.size == 1) "student" else "students"}",
                        onClick = { runImport() },
                        icon = Icons.Outlined.Upload,
                        loading = importing,
                        enabled = readyRows.isNotEmpty() && !reading && !importing,
                        fullWidth = true,
                    )
                }
            }
        }

        val lastOutcome = outcome
        if (lastOutcome != null) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Shield, contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Last import into ${lastOutcome.sectionName}",
                            fontFamily = DisplayFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 20.sp,
                            lineHeight = 26.sp,
                            color = c.ink,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${lastOutcome.created.size} created" +
                            if (lastOutcome.failed.isNotEmpty()) " · ${lastOutcome.failed.size} skipped" else "",
                        fontFamily = BodyFont,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = c.muted,
                    )
                }
                DividerLine()
                if (lastOutcome.failed.isEmpty()) {
                    Text(
                        "Every row was imported. Use the Credentials button at the top of the page to view and download the temporary passwords for ${lastOutcome.sectionName}.",
                        fontFamily = BodyFont,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = c.muted,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                } else {
                    lastOutcome.failed.forEachIndexed { index, row ->
                        if (index > 0) DividerLine()
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(row.regNo, fontFamily = MonoFont, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, color = c.ink)
                                Spacer(Modifier.width(8.dp))
                                Text(row.fullName.ifEmpty { "Unnamed row" }, fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, color = c.ink2)
                            }
                            Text(row.error, fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 16.sp, color = c.danger, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
    }
}
