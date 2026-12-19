package com.kirayabook.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kirayabook.app.R
import com.kirayabook.app.data.PhotoEntity
import com.kirayabook.app.share.Photos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import com.kirayabook.app.ui.theme.K

/** Opens the system camera or the photo picker and saves the picture to files/photos. */
class PhotoTaker(val camera: () -> Unit, val gallery: () -> Unit)

@Composable
fun rememberPhotoTaker(png: Boolean = false, onSaved: (String) -> Unit): PhotoTaker {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.photo_failed)
    val undo = LocalUndo.current
    val cam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = target?.let { File(it) }
        target = null
        if (!ok || f == null) return@rememberLauncherForActivityResult
        scope.launch {
            val name = withContext(Dispatchers.IO) { Photos.save(ctx, f, png) }
            if (name != null) onSaved(name) else undo?.show(failed)
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val name = withContext(Dispatchers.IO) { Photos.save(ctx, uri, png) }
            if (name != null) onSaved(name) else undo?.show(failed)
        }
    }
    return remember(cam, pick) {
        PhotoTaker(
            camera = {
                val f = Photos.cameraTarget(ctx)
                target = f.path
                runCatching { cam.launch(Photos.cameraUri(ctx, f)) }.onFailure { undo?.show(failed) }
            },
            gallery = { runCatching { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } },
        )
    }
}

/** A photo from files/photos, decoded small off the main thread. */
@Composable
fun Thumb(name: String, size: Dp, modifier: Modifier = Modifier, label: String? = null) {
    val ctx = LocalContext.current
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val bmp by produceState<android.graphics.Bitmap?>(null, name) {
        value = withContext(Dispatchers.IO) { Photos.load(ctx, name, px) }
    }
    Box(
        modifier.size(size).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), label, Modifier.size(size), contentScale = ContentScale.Crop)
        else Icon(Icons.Filled.Image, label, tint = MaterialTheme.colorScheme.outline)
    }
}

/** Full photo with Delete; Delete has Undo. */
@Composable
fun PhotoViewer(name: String, onDismiss: () -> Unit, onDelete: (() -> Unit)?) {
    val ctx = LocalContext.current
    val bmp by produceState<android.graphics.Bitmap?>(null, name) {
        value = withContext(Dispatchers.IO) { Photos.load(ctx, name, 1600) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Box(Modifier.fillMaxWidth().heightIn(min = 200.dp), contentAlignment = Alignment.Center) {
                bmp?.let { Image(it.asImageBitmap(), stringResource(R.string.photo), Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        dismissButton = onDelete?.let { del -> { TextButton(onClick = { onDismiss(); del() }) { Text(stringResource(R.string.delete), color = K.colors.overdue) } } },
    )
}

/** Thumbnails with "Camera" and "Gallery" buttons; tap a thumbnail to view or delete it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhotoStrip(title: String, hint: String?, photos: List<PhotoEntity>, onAdd: (String) -> Unit, onDelete: (PhotoEntity) -> Unit) {
    val taker = rememberPhotoTaker(onSaved = onAdd)
    var open by remember { mutableStateOf<PhotoEntity?>(null) }
    val photoLabel = stringResource(R.string.photo)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (photos.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            photos.forEachIndexed { i, p ->
                Thumb(p.fileName, 72.dp, Modifier.clickable(onClickLabel = photoLabel) { open = p }, label = "$photoLabel ${i + 1}")
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = taker.camera) {
                Icon(Icons.Filled.PhotoCamera, null, Modifier.padding(end = 6.dp)); Text(stringResource(R.string.camera))
            }
            OutlinedButton(onClick = taker.gallery) {
                Icon(Icons.Filled.Image, null, Modifier.padding(end = 6.dp)); Text(stringResource(R.string.gallery))
            }
        }
    }
    open?.let { p -> PhotoViewer(p.fileName, { open = null }) { onDelete(p) } }
}

/** "Pick from contacts" for a phone field: returns the contact's name and number, no permission needed. */
@Composable
fun rememberContactPicker(onPicked: (name: String, phone: String) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uri = res.data?.data ?: return@rememberLauncherForActivityResult
        runCatching {
            ctx.contentResolver.query(
                uri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null,
            )?.use { c -> if (c.moveToFirst()) onPicked(c.getString(0).orEmpty(), c.getString(1).orEmpty()) }
        }
    }
    return {
        runCatching { launcher.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }
    }
}

@Composable
fun ContactButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(Icons.Filled.Contacts, stringResource(R.string.pick_contact)) }
}
