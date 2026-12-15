package com.example.familyprotect.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.Phones
import com.example.familyprotect.ui.tr
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType

enum class ContactValidationError { EMPTY_NAME, PHONE_TOO_SHORT, DUPLICATE_PHONE }

private const val MIN_PHONE_DIGITS = 9

fun hasMinimumPhoneDigits(rawPhone: String): Boolean =
    Phones.normalize(rawPhone).count { it.isDigit() } >= MIN_PHONE_DIGITS

fun isDuplicatePhone(
    rawPhone: String,
    existing: List<FamilyContact>,
    editingIndex: Int? = null,
): Boolean {
    val norm = Phones.normalize(rawPhone)
    if (norm.isEmpty()) return false
    return existing.withIndex().any { (idx, contact) ->
        idx != editingIndex && Phones.normalize(contact.phone) == norm
    }
}

fun validateContact(
    name: String,
    phone: String,
    existing: List<FamilyContact>,
    editingIndex: Int? = null,
): ContactValidationError? = when {
    name.trim().isEmpty() -> ContactValidationError.EMPTY_NAME
    !hasMinimumPhoneDigits(phone) -> ContactValidationError.PHONE_TOO_SHORT
    isDuplicatePhone(phone, existing, editingIndex) -> ContactValidationError.DUPLICATE_PHONE
    else -> null
}

fun moveContactUp(list: List<FamilyContact>, index: Int): List<FamilyContact> {
    if (index <= 0 || index >= list.size) return list
    return list.toMutableList().apply {
        val item = removeAt(index)
        add(index - 1, item)
    }
}

fun upsertContact(
    list: List<FamilyContact>,
    contact: FamilyContact,
    editingIndex: Int? = null,
): List<FamilyContact> {
    val existingId = editingIndex?.let { list.getOrNull(it)?.id }
    val clean = contact.copy(
        name = contact.name.trim(),
        phone = Phones.normalize(contact.phone),
        relation = contact.relation.trim(),
        id = existingId ?: contact.id.trim().ifEmpty { java.util.UUID.randomUUID().toString() },
    )
    return if (editingIndex != null && editingIndex in list.indices) {
        list.toMutableList().apply { set(editingIndex, clean) }
    } else {
        list + clean
    }
}

fun upsertContactById(list: List<FamilyContact>, contact: FamilyContact): List<FamilyContact> {
    val idx = list.indexOfFirst { it.id == contact.id }.takeIf { it >= 0 }
    return upsertContact(list, contact, idx)
}

fun removeContactById(list: List<FamilyContact>, contactId: String): List<FamilyContact> =
    list.filterNot { it.id == contactId }

fun moveContactUpById(list: List<FamilyContact>, contactId: String): List<FamilyContact> {
    val idx = list.indexOfFirst { it.id == contactId }
    return moveContactUp(list, idx)
}

fun removeContactAt(list: List<FamilyContact>, index: Int): List<FamilyContact> {
    if (index !in list.indices) return list
    return list.toMutableList().apply { removeAt(index) }
}

@Composable
fun ContactEditorDialog(
    initial: FamilyContact?,
    existing: List<FamilyContact>,
    editingIndex: Int?,
    onSave: (FamilyContact) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initial, editingIndex) { mutableStateOf(initial?.name ?: "") }
    var phone by remember(initial, editingIndex) { mutableStateOf(initial?.phone ?: "") }
    var relation by remember(initial, editingIndex) { mutableStateOf(initial?.relation ?: "") }
    var confirmingNew by remember(initial, editingIndex) { mutableStateOf(false) }

    val phoneHasMinDigits = hasMinimumPhoneDigits(phone)
    val duplicatePhone = phoneHasMinDigits && isDuplicatePhone(phone, existing, editingIndex)
    val canSave = validateContact(name, phone, existing, editingIndex) == null

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Fp.Brand,
        unfocusedBorderColor = Fp.Line,
        errorBorderColor = Fp.Brand,
        focusedTextColor = Fp.Ink,
        unfocusedTextColor = Fp.Ink,
        cursorColor = Fp.Brand,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Fp.White,
        title = {
            Text(
                if (editingIndex == null) tr("Thêm người thân", "Add family member") else tr("Sửa người thân", "Edit family member"),
                style = FpType.Headline,
            )
        },
        text = {
            if (confirmingNew) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        tr("Xác nhận đúng tên và số điện thoại trước khi lưu vào danh sách tin cậy:", "Confirm name and phone number before saving:"),
                        style = FpType.Body,
                        color = Fp.Ink2,
                    )
                    Text(name.trim(), style = FpType.Headline, color = Fp.Ink)
                    Text(Phones.normalize(phone), style = FpType.Headline, color = Fp.Brand)
                    if (relation.isNotBlank()) {
                        Text(relation.trim(), style = FpType.Label, color = Fp.Ink2)
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("Tên", "Name"), style = FpType.Label, color = Fp.Ink)
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            singleLine = true,
                            textStyle = FpType.Body,
                            placeholder = { Text(tr("Ví dụ: Minh", "e.g. Minh"), style = FpType.Body, color = Fp.Ink3) },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Next,
                            ),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("Số điện thoại", "Phone number"), style = FpType.Label, color = Fp.Ink)
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            singleLine = true,
                            textStyle = FpType.Body.copy(fontFeatureSettings = "tnum"),
                            placeholder = { Text("0912 345 678", style = FpType.Body, color = Fp.Ink3) },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Phone,
                                imeAction = ImeAction.Next,
                            ),
                            isError = duplicatePhone,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (duplicatePhone) {
                            Text(
                                tr("Số điện thoại này đã có trong danh sách", "This phone number is already in the list"),
                                style = FpType.Small,
                                color = Fp.Brand,
                            )
                        } else if (phone.isNotBlank() && !phoneHasMinDigits) {
                            Text(
                                tr("Số điện thoại cần ít nhất 9 chữ số", "Phone number needs at least 9 digits"),
                                style = FpType.Small,
                                color = Fp.Ink2,
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("Quan hệ", "Relation"), style = FpType.Label, color = Fp.Ink)
                        OutlinedTextField(
                            value = relation,
                            onValueChange = { relation = it },
                            singleLine = true,
                            textStyle = FpType.Body,
                            placeholder = { Text(tr("Ví dụ: Con trai, Con gái", "e.g. Son, Daughter"), style = FpType.Body, color = Fp.Ink3) },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Done,
                            ),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (!canSave) return@TextButton
                    if (editingIndex == null && !confirmingNew) {
                        confirmingNew = true
                    } else {
                        onSave(
                            FamilyContact(
                                name = name.trim(),
                                phone = Phones.normalize(phone),
                                relation = relation.trim(),
                                id = initial?.id ?: java.util.UUID.randomUUID().toString(),
                            ),
                        )
                    }
                },
                enabled = canSave,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    if (confirmingNew) tr("Xác nhận lưu", "Confirm save") else tr("Lưu", "Save"),
                    style = FpType.Button,
                    color = if (canSave) Fp.Brand else Fp.Ink3,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    if (confirmingNew) confirmingNew = false else onDismiss()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(if (confirmingNew) tr("Sửa lại", "Back to edit") else tr("Hủy", "Cancel"), style = FpType.Button, color = Fp.Ink2)
            }
        },
    )
}
