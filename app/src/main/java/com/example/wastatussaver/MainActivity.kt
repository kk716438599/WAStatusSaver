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
            }
