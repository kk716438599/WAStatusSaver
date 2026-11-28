package com.example.wastatussaver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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

class MainActivity : ComponentActivity() {

    private val prefsName = "wa_status_saver_prefs"
    private val keyStatusUri = "status_folder_uri"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val db = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "wa_status_saver.db"
        ).build()

        setContent {
            MaterialTheme {
                WAStatusSaverApp(
                    db = db,
                    onLoadSavedUri = { loadSavedFolderUri() },
                    onSaveFolderUri = { uri -> saveFolderUri(uri) }
                )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WAStatusSaverApp(
    db: AppDatabase,
    onLoadSavedUri: () -> Uri? = { null },
    onSaveFolderUri: (Uri) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var statusFolderUri by remember { mutableStateOf(onLoadSavedUri()) }
    var statusFiles by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }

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
                    Button(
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

                    if (statusFiles.isEmpty()) {
                        Text(
                            text = if (statusFolderUri == null) {
                                "اختر مجلد الحالات لعرض الصور والفيديوهات المتاحة وحفظها."
                            } else {
                                "المجلد محدد ولكن لا توجد ملفات حالات ظاهرة حالياً. تأكد من مشاهدة حالة في واتساب ثم اضغط تحديث قائمة الحالات."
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
