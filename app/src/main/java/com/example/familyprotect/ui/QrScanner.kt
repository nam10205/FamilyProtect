package com.example.familyprotect.ui

import android.content.Context
import android.net.Uri
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

sealed interface QrScanOutcome {
    data class Success(val rawValue: String) : QrScanOutcome
    data object Empty : QrScanOutcome
    data object Cancelled : QrScanOutcome
    data class Unavailable(val reason: String) : QrScanOutcome
    data class Failure(val reason: String) : QrScanOutcome
}

/**
 * Launches the Play Services Google Code Scanner (no CAMERA runtime permission required) to scan a QR code.
 * Gracefully reports [QrScanOutcome.Unavailable] on devices/emulators without Google Play Services support.
 */
suspend fun scanQrFromCamera(ctx: Context, vi: Boolean): QrScanOutcome =
    suspendCancellableCoroutine { cont ->
        runCatching {
            val options = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .enableAutoZoom()
                .build()
            val scanner = GmsBarcodeScanning.getClient(ctx, options)
            scanner.startScan()
                .addOnSuccessListener { barcode ->
                    val raw = barcode.rawValue?.trim().orEmpty()
                    if (cont.isActive) {
                        cont.resume(if (raw.isEmpty()) QrScanOutcome.Empty else QrScanOutcome.Success(raw))
                    }
                }
                .addOnCanceledListener {
                    if (cont.isActive) cont.resume(QrScanOutcome.Cancelled)
                }
                .addOnFailureListener { exc ->
                    if (!cont.isActive) return@addOnFailureListener
                    val code = (exc as? MlKitException)?.errorCode
                    if (code == MlKitException.UNAVAILABLE || code == MlKitException.CODE_SCANNER_UNAVAILABLE ||
                        code == MlKitException.CODE_SCANNER_GOOGLE_PLAY_SERVICES_VERSION_TOO_OLD
                    ) {
                        cont.resume(
                            QrScanOutcome.Unavailable(
                                if (vi) {
                                    "Máy chưa hỗ trợ trình quét camera nhanh (Google Play Services). Bạn có thể chọn ảnh mã QR từ thư viện hoặc dán nội dung."
                                } else {
                                    "Live code scanner is unavailable on this device. Pick a QR image from your gallery or paste its content instead."
                                },
                            ),
                        )
                    } else {
                        cont.resume(
                            QrScanOutcome.Failure(
                                if (vi) "Chưa quét được mã QR bằng camera. Bạn có thể chọn ảnh mã QR từ thư viện."
                                else "Camera QR scan failed. Try picking the QR screenshot from your gallery.",
                            ),
                        )
                    }
                }
        }.onFailure {
            if (cont.isActive) {
                cont.resume(
                    QrScanOutcome.Unavailable(
                        if (vi) "Không khởi động được camera quét mã QR. Hãy chọn ảnh từ thư viện để thay thế."
                        else "Could not start the QR camera scanner. Pick an image from your gallery instead.",
                    ),
                )
            }
        }
    }

/**
 * Reads any QR code embedded inside a local image/screenshot URI on-device via ML Kit Barcode Scanning.
 */
suspend fun scanQrFromUri(ctx: Context, uri: Uri, vi: Boolean): QrScanOutcome {
    val image = withContext(Dispatchers.IO) {
        runCatching { InputImage.fromFilePath(ctx, uri) }.getOrNull()
    } ?: return QrScanOutcome.Failure(
        if (vi) "Không đọc được tệp ảnh mã QR đã chọn." else "Could not open the selected QR image.",
    )

    return suspendCancellableCoroutine { cont ->
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        val client = BarcodeScanning.getClient(options)
        cont.invokeOnCancellation { client.close() }
        client.process(image)
            .addOnSuccessListener { barcodes ->
                val raw = barcodes.firstNotNullOfOrNull { it.rawValue?.trim()?.takeIf(String::isNotEmpty) }
                if (cont.isActive) {
                    cont.resume(if (raw == null) QrScanOutcome.Empty else QrScanOutcome.Success(raw))
                }
            }
            .addOnFailureListener {
                if (cont.isActive) {
                    cont.resume(
                        QrScanOutcome.Failure(
                            if (vi) "Không quét được mã QR trong ảnh này. Hãy chọn ảnh rõ nét hơn."
                            else "Could not decode a QR code from this image.",
                        ),
                    )
                }
            }
            .addOnCompleteListener { client.close() }
    }
}
