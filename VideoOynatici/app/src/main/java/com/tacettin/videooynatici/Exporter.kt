package com.tacettin.videooynatici

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File

/** Seçilen parçaları sırayla tek MP4 dosyasında birleştirir. */
object SegmentExporter {
    fun start(
        ctx: Context,
        uri: Uri,
        segs: List<Segment>,
        removeAudio: Boolean,
        out: File,
        onCompleted: () -> Unit,
        onError: (String) -> Unit,
    ): Transformer {
        val items = segs.map { s ->
            val mi = MediaItem.Builder()
                .setUri(uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(s.startMs)
                        .setEndPositionMs(s.endMs)
                        .build()
                )
                .build()
            EditedMediaItem.Builder(mi).setRemoveAudio(removeAudio).build()
        }
        val composition = Composition.Builder(EditedMediaItemSequence(items))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
        val t = Transformer.Builder(ctx)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) = onCompleted()

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    out.delete()
                    onError("Video oluşturulamadı (${exportException.errorCodeName}).\n${exportException.message ?: ""}")
                }
            })
            .build()
        t.start(composition, out.absolutePath)
        return t
    }
}

@Composable
fun ExportDialogs(
    state: ExportState,
    partCount: Int,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    onPlay: (ExportState.Done) -> Unit,
    onShare: (ExportState.Done) -> Unit,
) {
    when (state) {
        is ExportState.Running -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Video oluşturuluyor…") },
            text = {
                Column {
                    LinearProgressIndicator(progress = { state.progress / 100f }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("%${state.progress} · $partCount parça birleştiriliyor")
                }
            },
            confirmButton = { TextButton(onClick = onCancel) { Text("İptal") } },
        )
        is ExportState.Done -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Kaydedildi ✓") },
            text = { Text("\"${state.name}.mp4\" Filmler/VideoOynatici klasörüne kaydedildi.") },
            confirmButton = { TextButton(onClick = { onPlay(state) }) { Text("Oynat") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { onShare(state) }) { Text("Paylaş") }
                    TextButton(onClick = onDismiss) { Text("Tamam") }
                }
            },
        )
        is ExportState.Failed -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Hata") },
            text = { Text(state.msg) },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Tamam") } },
        )
        ExportState.Idle -> {}
    }
}
