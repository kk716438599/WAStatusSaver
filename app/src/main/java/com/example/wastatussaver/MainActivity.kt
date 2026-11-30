package com.example.wastatussaver

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.room.Room
import com.example.wastatussaver.data.AppDatabase
import com.example.wastatussaver.data.MessageEntity
import com.example.wastatussaver.util.StatusHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream

class MainActivity : ComponentActivity() {

    private val prefsName = "wa_status_saver_prefs"
    private val keyStatusUri = "status_folder_uri"
    private var sharedUriState by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractSharedUri(intent)

        val db = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "wa_status_saver.db"
        ).build()

        setContent {
            MaterialTheme {
                WAStatusSaverApp(
                    db = db,
                    sharedUri = sharedUriState,
                    onClearSharedUri = { sharedUriState = null },
                    onLoadSavedUri = { loadSavedFolderUri() },
                    onSaveFolderUri = { uri -> saveFolderUri(uri) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedUri(intent)
    }

    private fun extractSharedUri(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (uri != null) {
                sharedUriState = uri
            }
        }
    }

    private fun saveFolderUri(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: SecurityException) {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        getSharedPreferences(prefsName, MODE_PRIVATE)
            .edit()
            .putString(keyStatusUri, uri.toString())
            .apply()
    }

    private fun loadSavedFolderUri(): Uri? {
        val saved = getSharedPreferences(prefsName, MODE_PRIVATE)
            .getString(keyStatusUri, null) ?: return null
        val uri = Uri.parse(saved)
        val hasPermission = contentResolver.persistedUriPermissions.any {
            it.uri == uri && (it.isReadPermission || it.isWritePermission)
        }
        return if (hasPermission) uri else null
    }
}

private fun saveUriToGallery(context: Context, uri: Uri): Boolean {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri)?.lowercase() ?: "image/jpeg"
    val isVideo = mime.startsWith("video/")
    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
        ?: if (isVideo) "mp4" else "jpg"
    val fileName = "WA_${System.currentTimeMillis()}.$ext"

    val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        if (isVideo) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
    } else {
        if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    }

    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val subFolder = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$subFolder/WAStatusSaver")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
    }

    val itemUri = resolver.insert(collection, values) ?: return false

    return try {
        val input = resolver.openInputStream(uri) ?: return false
        val output: OutputStream = resolver.openOutputStream(itemUri) ?: run {
            input.close()
            return false
        }

        input.use { inStream ->
            output.use { outStream ->
                inStream.copyTo(outStream)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val doneValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(itemUri, doneValues, null, null)
        }
        true
    } catch (_: Exception) {
        resolver.delete(itemUri, null, null)
        false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WAStatusSaverApp(
    db: AppDatabase,
    sharedUri: Uri? = null,
    onClearSharedUri: () -> Unit = {},
    onLoadSavedUri: () -> Uri? = { null },
    onSaveFolderUri: (Uri) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var statusFolderUri by remember { mutableStateOf(onLoadSavedUri()) }
    var statusFiles by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var pickedMediaUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    LaunchedEffect(sharedUri) {
        if (sharedUri != null) {
            selectedTab = 0
        }
    }

    LaunchedEffect(statusFolderUri) {
        val currentUri = statusFolderUri
        statusFiles = if (currentUri != null) {
            withContext(Dispatchers.IO) {
                StatusHelper.getStatusFiles(context, currentUri)
            }
        } else {
            emptyList()
        }
    }

    val messages by db.messageDao().getAllMessages().collectAsState(initial = emptyList())
    var senderInput by remember { mutableStateOf("") }
    var contentInput by remember { mutableStateOf("") }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            pickedMediaUris = uris
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            onSaveFolderUri(uri)
            statusFolderUri = uri
            scope.launch {
                statusFiles = withContext(Dispatchers.IO) {
                    StatusHelper.getStatusFiles(context, uri)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "WAStatusSaver",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "برمجة واعداد كريم الشرعبي",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "برمجة كريم الشرعبي",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp, horizontal = 16.dp)
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("الحالات") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("الرسائل") }
                )
            }

            if (selectedTab == 0) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                    if (sharedUri != null) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "تم استقبال وسائط للمشاركة",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val saved = withContext(Dispatchers.IO) {
                                                saveUriToGallery(context, sharedUri)
                                            }
                                            snackbarHostState.showSnackbar(
                                                if (saved) "تم حفظ الوسائط في المعرض بنجاح"
                                                else "تعذر حفظ الوسائط"
                                            )
                                            if (saved) onClearSharedUri()
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("حفظ الوسائط في المعرض")
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    Button(
                        onClick = {
                            mediaPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddPhotoAlternate,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text("اختيار صور أو فيديوهات لحفظها في المعرض")
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = { folderPickerLauncher.launch(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            if (statusFolderUri == null) "اختيار مجلد الحالات (.Statuses)"
                            else "تغيير مجلد الحالات"
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (statusFolderUri != null) {
                        Button(
                            onClick = {
                                scope.launch {
                                    statusFiles = withContext(Dispatchers.IO) {
                                        StatusHelper.getStatusFiles(context, statusFolderUri!!)
                                    }
                                    snackbarHostState.showSnackbar(
                                        "عدد الحالات الموجودة: ${statusFiles.size}"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("تحديث قائمة الحالات")
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (pickedMediaUris.isNotEmpty()) {
                        Text(
                            text = "الملفات المختارة (${pickedMediaUris.size}):",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LazyColumn(
                            modifier = Modifier.weight(1f, fill = false),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(pickedMediaUris, key = { it.toString() }) { mediaUri ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = mediaUri.lastPathSegment ?: "ملف وسائط",
                                            modifier = Modifier.weight(1f),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    val saved = withContext(Dispatchers.IO) {
                                                        saveUriToGallery(context, mediaUri)
                                                    }
                                                    snackbarHostState.showSnackbar(
                                                        if (saved) "تم حفظ الملف في المعرض بنجاح"
                                                        else "تعذر حفظ الملف"
                                                    )
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Download,
                                                contentDescription = "حفظ"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    if (statusFiles.isEmpty()) {
                        Text(
                            text = if (statusFolderUri == null) {
                                "اضغط اختيار صور أو فيديوهات لحفظها مباشرة في المعرض، أو شارك وسائط إلى التطبيق."
                            } else {
                                "مجلد .Statuses في أندرويد 14 قد يظهر فارغاً بسبب قيود النظام؛ استخدم زر اختيار الصور أو الفيديوهات لحفظها مباشرة في المعرض."
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(statusFiles, key = { it.uri.toString() }) { file ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = file.name ?: "ملف حالة",
                                            modifier = Modifier.weight(1f),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    val saved = withContext(Dispatchers.IO) {
                                                        StatusHelper.saveStatusToGallery(context, file)
                                                    }
                                                    snackbarHostState.showSnackbar(
                                                        if (saved) "تم حفظ الحالة بنجاح"
                                                        else "تعذر حفظ الحالة"
                                                    )
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Download,
                                                contentDescription = "حفظ"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                    OutlinedTextField(
                        value = senderInput,
                        onValueChange = { senderInput = it },
                        label = { Text("اسم المرسل أو الرقم") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = contentInput,
                        onValueChange = { contentInput = it },
                        label = { Text("نص الرسالة لحفظها") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            val sender = senderInput.trim()
                            val content = contentInput.trim()
                            if (sender.isNotEmpty() && content.isNotEmpty()) {
                                scope.launch(Dispatchers.IO) {
                                    db.messageDao().insertMessage(
                                        MessageEntity(
                                            sender = sender,
                                            content = content,
                                            timestamp = System.currentTimeMillis()
                                        )
                                    )
                                }
                                senderInput = ""
                                contentInput = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("حفظ الرسالة")
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = msg.sender,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = msg.content,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        if (msg.isDeleted) {
                                            Text(
                                                text = "معلّمة كمحذوفة",
                                                color = MaterialTheme.colorScheme.error,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                    if (!msg.isDeleted) {
                                        IconButton(
                                            onClick = {
                                                scope.launch(Dispatchers.IO) {
                                                    db.messageDao().markAsDeleted(msg.id)
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "تحديد كمحذوفة"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
