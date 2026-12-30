package com.debtledger.app.ui.forms

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.debtledger.app.R
import com.debtledger.app.data.local.Direction
import com.debtledger.app.data.local.LedgerTransaction
import com.debtledger.app.data.local.PartyType
import com.debtledger.app.data.usecase.TransactionInput
import com.debtledger.app.ui.components.AppButton
import com.debtledger.app.ui.components.AppChip
import com.debtledger.app.ui.components.AppDatePickerDialog
import com.debtledger.app.ui.components.ButtonKind
import com.debtledger.app.ui.components.CenterDialog
import com.debtledger.app.ui.components.ConfirmDialog
import com.debtledger.app.ui.theme.AppShapes
import com.debtledger.app.ui.theme.AppTheme
import com.debtledger.app.ui.theme.Palette
import com.debtledger.app.ui.theme.Spacing
import com.debtledger.app.export.MessageSender
import com.debtledger.app.ui.theme.isDarkTheme
import com.debtledger.app.ui.util.ImageStore
import com.debtledger.app.ui.util.LocalActivity
import com.debtledger.app.ui.util.formatAmount
import com.debtledger.app.ui.util.parseNumber
import com.debtledger.app.ui.util.plainNumber
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DirectionToggle(text: String, selected: Boolean, accent: Color, accentBg: Color, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = AppShapes.Input,
        color = if (selected) accentBg else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) accent else MaterialTheme.colorScheme.outline),
    ) {
        Box(Modifier.padding(vertical = Spacing.sm, horizontal = Spacing.sm), contentAlignment = Alignment.Center) {
            Text(
                text, style = MaterialTheme.typography.labelLarge,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** سطر واحد من القيد: المبلغ والعدد والوصف. */
data class EntryLine(val amount: String = "", val qty: String = "", val details: String = "") : java.io.Serializable

private const val MAX_LINES = 30

private fun parseQty(text: String): Int? =
    if (text.isBlank()) 1
    else parseNumber(text)?.takeIf { it >= 1.0 && it <= 1_000_000.0 && it == Math.floor(it) }?.toInt()

private fun EntryLine.isBlankLine() = amount.isBlank() && qty.isBlank() && details.isBlank()

@Composable
private fun LineEditor(
    index: Int,
    count: Int,
    line: EntryLine,
    onChange: (EntryLine) -> Unit,
    onFocus: () -> Unit,
    onRemove: () -> Unit,
) {
    val boxed = count > 1
    Column(
        Modifier.fillMaxWidth().then(
            if (boxed) Modifier.background(MaterialTheme.colorScheme.surfaceVariant, AppShapes.Input).padding(Spacing.sm) else Modifier
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        if (boxed) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.line_n, index + 1), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) { Icon(Icons.Rounded.Close, stringResource(R.string.remove_line)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            CompactField(
                line.amount, { onChange(line.copy(amount = it)) }, stringResource(R.string.field_amount),
                Modifier.weight(2f).onFocusChanged { if (it.isFocused) onFocus() }, KeyboardType.Decimal,
            )
            CompactField(
                line.qty, { onChange(line.copy(qty = it)) }, stringResource(R.string.field_qty),
                Modifier.weight(1f).onFocusChanged { if (it.isFocused) onFocus() }, KeyboardType.Number,
            )
        }
        CompactField(
            line.details, { onChange(line.copy(details = it)) }, stringResource(R.string.field_details),
            Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransactionDialog(
    vm: FormsViewModel,
    fixedPartyId: String?,
    initialDirection: Direction,
    editing: LedgerTransaction?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val colors = AppTheme.colors
    val parties by vm.parties.collectAsStateWithLifecycle()
    val currencies by vm.currencies.collectAsStateWithLifecycle()
    val rates by vm.rates.collectAsStateWithLifecycle()
    val chips by vm.chips.collectAsStateWithLifecycle()
    val base by vm.baseCurrency.collectAsStateWithLifecycle()

    var partyId by rememberSaveable { mutableStateOf(editing?.partyId ?: fixedPartyId) }
    var direction by rememberSaveable { mutableStateOf(editing?.direction ?: initialDirection) }
    var currency by rememberSaveable { mutableStateOf(editing?.originalCurrency ?: "") }
    var dateDay by rememberSaveable { mutableLongStateOf(editing?.txDate?.toEpochDay() ?: LocalDate.now().toEpochDay()) }
    var lines by rememberSaveable {
        mutableStateOf(
            arrayListOf(
                EntryLine(
                    amount = editing?.originalAmount?.let(::plainNumber).orEmpty(),
                    qty = editing?.quantity?.toString().orEmpty(),
                    details = editing?.description.orEmpty(),
                )
            )
        )
    }
    var activeLine by rememberSaveable { mutableIntStateOf(0) }
    var rateText by rememberSaveable { mutableStateOf(editing?.exchangeRateUsed?.let(::plainNumber) ?: "") }
    var receiptPath by rememberSaveable { mutableStateOf(editing?.receiptImagePath) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var committed by remember { mutableStateOf(false) }
    val currentReceipt by rememberUpdatedState(receiptPath)
    DisposableEffect(Unit) {
        onDispose {
            val p = currentReceipt
            if (!committed && p != null && p != editing?.receiptImagePath && activity?.isChangingConfigurations != true) {
                File(p).delete()
            }
        }
    }

    fun updateLine(i: Int, line: EntryLine) {
        if (i in lines.indices) lines = ArrayList(lines).also { it[i] = line }
    }

    val cur = currency.ifBlank { base }
    LaunchedEffect(cur, rates, base) {
        if (cur == base) rateText = ""
        else if (editing == null || cur != editing.originalCurrency) rateText = rates[cur]?.let(::plainNumber) ?: ""
    }

    fun importImage(uri: Uri, temp: File? = null) {
        scope.launch {
            val path = withContext(Dispatchers.IO) { ImageStore.importUri(context, uri) }
            temp?.delete()
            if (path != null) {
                val old = receiptPath
                if (old != null && old != editing?.receiptImagePath) File(old).delete()
                receiptPath = path
                errorRes = null
            } else {
                errorRes = R.string.err_image
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) importImage(uri)
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = cameraPath?.let { File(it) }
        if (ok && file != null) importImage(FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file), file)
    }

    val total = lines.sumOf { (parseNumber(it.amount) ?: 0.0) * (parseQty(it.qty) ?: 1) }
    val filledCount = lines.count { parseNumber(it.amount) != null }
    val date = LocalDate.ofEpochDay(dateDay)
    val isSupplier = parties.firstOrNull { it.id == partyId }?.type == PartyType.SUPPLIER

    CenterDialog(
        title = stringResource(if (editing == null) R.string.tx_title else R.string.tx_edit_title),
        onDismiss = onDismiss,
        compact = true,
    ) {
        CompactDropdown(
            label = stringResource(R.string.field_account),
            value = parties.firstOrNull { it.id == partyId }?.name ?: "",
            options = parties.map { it.id to it.name },
            onSelect = { partyId = it },
            modifier = Modifier.fillMaxWidth(),
            enabled = fixedPartyId == null && editing == null,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            DirectionToggle(
                stringResource(if (isSupplier) R.string.ledger_debit_supplier else R.string.tx_add_debt), direction == Direction.DEBIT,
                colors.debt, colors.debtSurface, { direction = Direction.DEBIT }, Modifier.weight(1f),
            )
            DirectionToggle(
                stringResource(if (isSupplier) R.string.ledger_credit_supplier else R.string.tx_add_credit), direction == Direction.CREDIT,
                colors.credit, colors.creditSurface, { direction = Direction.CREDIT }, Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            CompactDropdown(
                label = stringResource(R.string.field_currency),
                value = cur,
                options = currencies.map { it.code to (it.name + " (" + it.code + ")") }.ifEmpty { listOf(base to base) },
                onSelect = { currency = it },
                modifier = Modifier.weight(1f),
            )
            CompactDateField(stringResource(R.string.field_date), date.toString(), { showDate = true }, Modifier.weight(1f))
        }
        if (cur != base) {
            CompactField(rateText, { rateText = it }, stringResource(R.string.field_rate) + " (1 " + cur + " = ? " + base + ")", Modifier.fillMaxWidth(), KeyboardType.Decimal)
        }
        lines.forEachIndexed { i, line ->
            LineEditor(
                index = i,
                count = lines.size,
                line = line,
                onChange = { updateLine(i, it) },
                onFocus = { activeLine = i },
                onRemove = {
                    lines = ArrayList(lines).also { it.removeAt(i) }
                    activeLine = activeLine.coerceIn(0, lines.lastIndex)
                },
            )
        }
        if (editing == null) {
            AppButton(
                stringResource(R.string.add_line),
                { lines = ArrayList(lines + EntryLine()); activeLine = lines.lastIndex },
                Modifier.fillMaxWidth().height(36.dp), ButtonKind.Outline, Icons.Rounded.Add, enabled = lines.size < MAX_LINES,
            )
        }
        if (chips.isNotEmpty()) {
            val target = activeLine.coerceIn(0, lines.lastIndex)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                chips.forEach { chip ->
                    AppChip(
                        chip.label, lines.getOrNull(target)?.details == chip.label,
                        { updateLine(target, lines[target].copy(details = chip.label)); vm.useChip(chip.label) },
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            InfoButton(stringResource(R.string.attach_camera), Icons.Rounded.PhotoCamera, {
                runCatching {
                    val dir = File(context.cacheDir, "captures").apply { mkdirs() }
                    val file = File(dir, UUID.randomUUID().toString() + ".jpg")
                    cameraPath = file.absolutePath
                    cameraLauncher.launch(FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file))
                }.onFailure { errorRes = R.string.err_camera }
            }, Modifier.weight(1f).height(36.dp))
            AppButton(
                stringResource(R.string.attach_gallery),
                { galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                Modifier.weight(1f).height(36.dp), ButtonKind.Outline, Icons.Rounded.PhotoLibrary,
            )
        }
        receiptPath?.let { path ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                AsyncImage(
                    model = File(path), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)),
                )
                TextButton(onClick = {
                    if (path != editing?.receiptImagePath) File(path).delete()
                    receiptPath = null
                }) { Text(stringResource(R.string.remove), color = colors.debt) }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(if (isDarkTheme()) Palette.DSurfaceVariant else Palette.LOnSurface, AppShapes.Input).padding(Spacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(stringResource(R.string.total_label), style = MaterialTheme.typography.labelLarge, color = Color.White)
                Text(stringResource(R.string.lines_count, maxOf(filledCount, 1)), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
            }
            Text(formatAmount(total) + " " + cur, style = MaterialTheme.typography.titleMedium, color = Color.White)
        }
        errorRes?.let { Text(stringResource(it), style = MaterialTheme.typography.labelLarge, color = colors.debt) }
        AppButton(
            text = stringResource(R.string.save),
            onClick = {
                val rateValue = if (cur == base || rateText.isBlank()) null else parseNumber(rateText)
                if (cur != base && rateText.isNotBlank() && rateValue == null) { errorRes = R.string.err_rate_invalid; return@AppButton }
                val entries = if (editing != null) lines.take(1) else lines.filter { !it.isBlankLine() }
                if (entries.isEmpty()) { errorRes = R.string.err_amount_invalid; return@AppButton }
                val inputs = mutableListOf<TransactionInput>()
                for (l in entries) {
                    val a = parseNumber(l.amount)
                    if (a == null || !a.isFinite() || a <= 0.0) { errorRes = R.string.err_amount_invalid; return@AppButton }
                    val q = parseQty(l.qty)
                    if (q == null) { errorRes = R.string.err_quantity_invalid; return@AppButton }
                    inputs.add(
                        TransactionInput(
                            id = editing?.id,
                            partyId = partyId.orEmpty(),
                            direction = direction,
                            currency = cur,
                            unitAmount = a,
                            quantity = if (l.qty.isBlank()) null else q,
                            rateOverride = rateValue,
                            date = date,
                            description = l.details,
                            receiptPath = receiptPath,
                        )
                    )
                }
                saving = true
                scope.launch {
                    val err = if (editing != null) vm.saveTransaction(inputs[0]) else vm.saveTransactions(inputs)
                    saving = false
                    if (err == null) {
                        committed = true
                        if (editing == null) {
                            val op = context.getString(if (direction == Direction.DEBIT) R.string.op_debit else R.string.op_credit)
                            val sum = inputs.sumOf { it.unitAmount * (it.quantity ?: 1) }
                            val descs = inputs.map { it.description.trim() }.filter { it.isNotEmpty() }
                            val tail = if (descs.isEmpty()) "" else " - " + descs.joinToString("، ")
                            val msg = vm.composeAutoMessage(partyId.orEmpty(), op + ": " + formatAmount(sum) + " " + cur + tail)
                            if (msg != null && activity != null) MessageSender.open(activity, msg.phone, msg.text)
                        }
                        onDismiss()
                    } else {
                        errorRes = err
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().height(40.dp),
            kind = ButtonKind.Credit,
            enabled = !saving,
        )
        if (editing != null) {
            AppButton(stringResource(R.string.delete), { showDelete = true }, Modifier.fillMaxWidth().height(36.dp), ButtonKind.Outline)
        }
    }

    if (showDate) {
        AppDatePickerDialog(date, { dateDay = it.toEpochDay(); showDate = false }, { showDate = false })
    }
    if (showDelete && editing != null) {
        ConfirmDialog(
            title = stringResource(R.string.delete_confirm_title),
            message = stringResource(R.string.delete_tx_msg),
            confirmText = stringResource(R.string.delete),
            cancelText = stringResource(R.string.cancel),
            onConfirm = {
                scope.launch {
                    val err = vm.deleteTransaction(editing.id)
                    showDelete = false
                    if (err == null) onDismiss() else errorRes = err
                }
            },
            onDismiss = { showDelete = false },
            destructive = true,
        )
    }
}
