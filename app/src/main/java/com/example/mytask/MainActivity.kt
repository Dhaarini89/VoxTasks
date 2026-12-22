package com.example.mytask

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.RecognitionListener
import android.Manifest
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HomeScreen()
                }
            }
        }
    }
}

// SHARED HELPERS

// SHARED LOCAL COMMAND HANDLING: only Complete and Delete are handled here.
private enum class LocalVoiceAction {
    COMPLETE,
    DELETE,
    NONE
}

private fun detectLocalVoiceAction(text: String): LocalVoiceAction {
    val hasDelete = Regex("\\b(delete|remove)\\b", RegexOption.IGNORE_CASE)
        .containsMatchIn(text)
    val hasComplete = Regex(
        "\\b(done|completed|finished|finish)\\b" +
                "|\\b(mark|set)\\b.*\\b(complete|completed|done)\\b" +
                "|\\b(is|was|has been|have been)\\b.*\\bcomplete\\b",
        RegexOption.IGNORE_CASE
    ).containsMatchIn(text)

    return when {
        hasDelete && !hasComplete -> LocalVoiceAction.DELETE
        hasComplete && !hasDelete -> LocalVoiceAction.COMPLETE
        else -> LocalVoiceAction.NONE
    }
}

// Normalise common spoken forms so “completed buying milk” can match “Buy milk”.
private fun normalizeCommandText(text: String): String {
    val spokenWordReplacements = mapOf(
        "buying" to "buy",
        "doing" to "do",
        "calling" to "call",
        "booking" to "book",
        "cleaning" to "clean",
        "washing" to "wash",
        "paying" to "pay",
        "sending" to "send",
        "taking" to "take",
        "making" to "make",
        "getting" to "get",
        "picking" to "pick",
        "writing" to "write",
        "reading" to "read"
    )

    return text.lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .joinToString(" ") { word -> spokenWordReplacements[word] ?: word }
}

// Checks whether an existing task/item name appears anywhere in the spoken sentence.
private fun commandMentionsItem(command: String, itemName: String): Boolean {
    val normalizedCommand = normalizeCommandText(command)
    val normalizedItem = normalizeCommandText(itemName)
    if (normalizedCommand.isBlank() || normalizedItem.isBlank()) return false

    return " $normalizedCommand ".contains(" $normalizedItem ")
}


private fun showMessage(context: android.content.Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

private fun extractJsonObject(response: String): JSONObject {
    val start = response.indexOf("{")
    val end = response.lastIndexOf("}")
    if (start == -1 || end <= start) {
        throw IllegalStateException("Invalid AI response")
    }
    return JSONObject(response.substring(start, end + 1))
}

// Final speech results are handled separately from temporary partial text.
@Composable
private fun rememberVoxSpeechRecognizer(
    onPartialText: (String) -> Unit,
    onFinalText: (String) -> Unit,
    onError: (String) -> Unit
): SpeechRecognizer? {
    val context = LocalContext.current
    val latestPartial by rememberUpdatedState(onPartialText)
    val latestFinal by rememberUpdatedState(onFinalText)
    val latestError by rememberUpdatedState(onError)

    val recognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            null
        }
    }

    DisposableEffect(recognizer) {
        if (recognizer != null) {
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                    if (!text.isNullOrBlank()) latestPartial(text)
                }

                override fun onResults(results: Bundle?) {
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                    if (!text.isNullOrBlank()) latestFinal(text)
                    else latestError("I couldn't recognise that. Please try again.")
                }

                override fun onError(error: Int) {
                    latestError(
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "I couldn't recognise that. Please try again."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't hear anything. Please try again."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                            else -> "Voice recognition stopped. Please try again."
                        }
                    )
                }
            })
        }
        onDispose {
            recognizer?.cancel()
            recognizer?.destroy()
        }
    }
    return recognizer
}

private fun createInAppSpeechIntent(): Intent {
    return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    }
}

// Animated equalizer bars shown in the listening dialog instead of a second mic icon.
@Composable
private fun ListeningWaveform(color: Color, isListening: Boolean) {
    val transition = rememberInfiniteTransition(label = "wave")
    val offsets = listOf(0, 150, 300, 150, 0)

    Row(
        modifier = Modifier.height(44.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        offsets.forEach { offset ->
            val animatedHeight by transition.animateFloat(
                initialValue = 12f,
                targetValue = 44f,
                animationSpec = infiniteRepeatable(
                    animation = tween(600, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                    initialStartOffset = StartOffset(offset)
                ),
                label = "bar"
            )
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(if (isListening) animatedHeight.dp else 12.dp)
                    .background(color, RoundedCornerShape(50))
            )
        }
    }
}

// This dialog has no action buttons. It closes when final speech is received.
@Composable
private fun VoiceListeningDialog(
    text: String,
    isListening: Boolean,
    themeColor: Color
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .shadow(12.dp, RoundedCornerShape(28.dp))
                .border(1.5.dp, themeColor, RoundedCornerShape(28.dp)),
            shape = RoundedCornerShape(28.dp),
            color = Color.White
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (isListening) "Listening..." else "Processing...",
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold,
                    color = themeColor
                )
                Spacer(Modifier.height(6.dp))
                Text("Speak naturally", color = Color(0xFF686878), fontSize = 15.sp)
                Spacer(Modifier.height(18.dp))
                Box(
                    modifier = Modifier
                        .size(94.dp)
                        .background(themeColor.copy(alpha = 0.10f), CircleShape)
                        .border(2.dp, themeColor.copy(alpha = 0.22f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    ListeningWaveform(color = themeColor, isListening = isListening)
                }
                Spacer(Modifier.height(16.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = themeColor.copy(alpha = 0.10f)
                ) {
                    Text(
                        text = text.ifBlank { "Your words will appear here..." },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        color = if (text.isBlank()) Color.Gray else Color(0xFF333344),
                        fontSize = 16.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        minLines = 2
                    )
                }
            }
        }
    }
}

// Popup shown while the AI model is working. Cannot be dismissed; closes automatically.
@Composable
private fun AiLoadingDialog(themeColor: Color, message: String) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .shadow(12.dp, RoundedCornerShape(28.dp))
                .border(1.5.dp, themeColor, RoundedCornerShape(28.dp)),
            shape = RoundedCornerShape(28.dp),
            color = Color.White
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(48.dp),
                    strokeWidth = 4.dp,
                    color = themeColor
                )
                Spacer(Modifier.height(20.dp))
                Text(
                    text = message,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = themeColor
                )
                Spacer(Modifier.height(6.dp))
                Text("Please wait a moment", color = Color(0xFF686878), fontSize = 15.sp)
            }
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun TodoRowAnimation(
    content: @Composable () -> Unit
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = true,
        enter = fadeIn(
            animationSpec = tween(durationMillis = 450)
        ),
        exit = fadeOut(
            animationSpec = tween(durationMillis = 250)
        )
    ) {
        content()
    }
}

// TO-DO SCREEN
fun formatDueDate(dateText: String): String {
    return try {
        val inputFormat = SimpleDateFormat(
            "yyyy-MM-dd",
            Locale.US
        ).apply {
            isLenient = false
        }

        val date = inputFormat.parse(dateText)
            ?: return dateText

        val outputFormat = SimpleDateFormat(
            "dd MMM yyyy",
            Locale.getDefault()
        )

        outputFormat.format(date)

    } catch (e: Exception) {
        // Keep older dates readable if they aren't in the new format.
        dateText
    }
}

@Composable
fun TodoScreen() {
    val context = LocalContext.current
    val database = remember { TaskDatabase.getDatabase(context) }
    val todoDao = remember { database.todoDao() }
    val todos by todoDao.getAllTodos().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val todoListState = rememberLazyListState()

    // When a new task is added (highest id changes), jump to the top so it is visible.
    LaunchedEffect(todos.maxOfOrNull { it.id }) {
        if (todos.isNotEmpty()) todoListState.animateScrollToItem(0)
    }

    var manualTaskText by remember { mutableStateOf("") }
    var isListening by remember { mutableStateOf(false) }
    var showListeningDialog by remember { mutableStateOf(false) }
    var recognizedSpeech by remember { mutableStateOf("") }
    var isProcessing by remember { mutableStateOf(false) }

    fun handleVoiceCommand(spokenText: String) {
        if (isProcessing) return
        val command = spokenText.trim()
        if (command.isBlank()) {
            showMessage(context, "No task detected. Please try again.")
            return
        }

        scope.launch {
            try {
                when (detectLocalVoiceAction(command)) {
                    LocalVoiceAction.COMPLETE -> {
                        val matchingTodos = todos.filter { commandMentionsItem(command, it.title) }
                        if (matchingTodos.isEmpty()) {
                            showMessage(context, "Couldn't find a matching task in that sentence.")
                        } else {
                            var completedCount = 0
                            matchingTodos.filterNot { it.isDone }.forEach { todo ->
                                todoDao.updateTodo(todo.copy(isDone = true))
                                completedCount++
                            }
                            if (completedCount > 0) {
                                todoListState.animateScrollToItem(0)
                                showMessage(context, "$completedCount task(s) completed.")
                            } else {
                                showMessage(context, "The matching task(s) are already completed.")
                            }
                        }
                        return@launch
                    }

                    LocalVoiceAction.DELETE -> {
                        val matchingTodos = todos.filter { commandMentionsItem(command, it.title) }
                        if (matchingTodos.isEmpty()) {
                            showMessage(context, "Couldn't find a matching task in that sentence.")
                        } else {
                            matchingTodos.forEach { todoDao.deleteTodo(it) }
                            showMessage(context, "${matchingTodos.size} task(s) deleted.")
                        }
                        return@launch
                    }

                    LocalVoiceAction.NONE -> Unit
                }

                // All other requests, including adding and editing, go to the AI model.
                val requestText = command

                val prompt = """
                    Extract actionable to-do tasks from the user's input.
                    Return ONLY valid JSON in this format:
                    {
                      "tasks": [
                        {
                          "title": "Example task",
                          "dueDate": ""
                        }
                      ]
                    }
                    Rules:
                    - Extract only tasks explicitly mentioned by the user.
                    - Extract every separate task mentioned.
                    - Keep task titles short and clear.
                    - Include a due date only if the user explicitly mentions one.
                    - If no due date is mentioned, use an empty string.
                    - Resolve words like today, tomorrow and day after tomorrow
                      using the current date provided in the instructions.
                    - Convert relative dates into exact calendar dates.
                    - Always return dueDate in yyyy-MM-dd format.
                    - Never invent a due date that the user did not mention.
                    - Do not invent additional tasks.
                    - If no task is mentioned, return {"tasks": []}.
                    - Do not include explanations or Markdown.
                    User's input: $requestText
                """.trimIndent()

                isProcessing = true
                val aiResponse = try {
                    withTimeout(30_000) { GemmaClient.ask(prompt) }
                } catch (e: TimeoutCancellationException) {
                    showMessage(context, "The AI is taking too long. Please try again.")
                    return@launch
                } catch (e: Exception) {
                    showMessage(context, "Unable to connect to AI. Please try again.")
                    return@launch
                }

                val taskArray = try {
                    extractJsonObject(aiResponse).optJSONArray("tasks")
                        ?: throw IllegalStateException("Tasks field missing")
                } catch (e: Exception) {
                    showMessage(context, "Couldn't understand the task. Please try again.")
                    return@launch
                }

                val extractedTasks = mutableListOf<TodoEntity>()
                for (i in 0 until taskArray.length()) {
                    val item = taskArray.optJSONObject(i) ?: continue
                    val title = item.optString("title", "").trim()
                    val dueDateText = item.optString("dueDate", "").trim()
                    if (title.isBlank()) continue
                    val dueDate = dueDateText.takeUnless {
                        it.isBlank() || it.equals("null", ignoreCase = true)
                    }
                    extractedTasks.add(TodoEntity(title = title, dueDate = dueDate, isDone = false))
                }

                if (extractedTasks.isEmpty()) {
                    showMessage(context, "No task detected. Please try again.")
                    return@launch
                }

                val newTasks = extractedTasks.distinctBy { it.title.lowercase() }.filter { newTask ->
                    todos.none { it.title.equals(newTask.title, ignoreCase = true) }
                }

                if (newTasks.isEmpty()) {
                    showMessage(context, "No new tasks to add.")
                    return@launch
                }

                newTasks.forEach { todoDao.insertTodo(it) }
                showMessage(context, "${newTasks.size} task(s) added.")
            } catch (e: Exception) {
                showMessage(context, "Something went wrong. Please try again.")
            } finally {
                isProcessing = false
            }
        }
    }

    val speechRecognizer = rememberVoxSpeechRecognizer(
        onPartialText = { recognizedSpeech = it },
        onFinalText = { finalText ->
            recognizedSpeech = finalText
            isListening = false
            showListeningDialog = false
            handleVoiceCommand(finalText)
            recognizedSpeech = ""
        },
        onError = { message ->
            isListening = false
            showListeningDialog = false
            recognizedSpeech = ""
            showMessage(context, message)
        }
    )

    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            recognizedSpeech = ""
            showListeningDialog = true
            isListening = true
            try {
                speechRecognizer?.startListening(createInAppSpeechIntent())
                    ?: run {
                        isListening = false
                        showListeningDialog = false
                        showMessage(context, "Voice recognition isn't available on this device.")
                    }
            } catch (e: Exception) {
                isListening = false
                showListeningDialog = false
                showMessage(context, "Unable to start voice recognition.")
            }
        } else showMessage(context, "Please allow microphone access to use voice input.")
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = manualTaskText,
                    onValueChange = { manualTaskText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Type a task here...") },
                    leadingIcon = {
                        Icon(Icons.Default.Edit, contentDescription = "Edit task", tint = Color(0xFF4E55B5))
                    },
                    shape = RoundedCornerShape(14.dp),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        val text = manualTaskText.trim()
                        if (text.isNotBlank()) {
                            handleVoiceCommand(text)
                            manualTaskText = ""
                        } else {
                            showMessage(context, "Please type a task first.")
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    enabled = !isProcessing,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8E7ABD)),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)
                ) { Text("OK") }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                "My Tasks (${todos.size})",
                style = MaterialTheme.typography.titleLarge,
                color = Color(0xFF39334D)
            )
            Spacer(modifier = Modifier.height(6.dp))



            Spacer(modifier = Modifier.height(10.dp))

            if (todos.isEmpty()) {
                Text(
                    "No tasks yet. Type a task above or tap the mic.",
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                LazyColumn(
                    state = todoListState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = todos.sortedWith(compareBy<TodoEntity> { it.isDone }.thenByDescending { it.id }),
                        key = { it.id }
                    ) { todo ->

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = tween(450),
                                    fadeOutSpec = tween(250),
                                    placementSpec = spring()
                                ),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = Color(0xFFF7F5FB)
                            ),
                            elevation = CardDefaults.cardElevation(
                                defaultElevation = 1.dp
                            )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = todo.isDone,
                                    onCheckedChange = { checked ->
                                        scope.launch {
                                            try {
                                                todoDao.updateTodo(todo.copy(isDone = checked))
                                                // Keep the screen at the top after completing a task.
                                                if (checked) {
                                                    todoListState.animateScrollToItem(0)
                                                }
                                            } catch (e: Exception) {
                                                showMessage(context, "Couldn't update the task.")
                                            }
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = Color(0xFF8E7ABD))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = todo.title,
                                        color = if (todo.isDone) Color.Gray else Color(0xFF39334D),
                                        textDecoration = if (todo.isDone) TextDecoration.LineThrough else TextDecoration.None,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    if (!todo.dueDate.isNullOrBlank()) {
                                        Text(
                                            "Due: ${formatDueDate(todo.dueDate)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.Gray
                                        )
                                    }
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        try {
                                            todoDao.deleteTodo(todo)
                                        } catch (e: Exception) {
                                            showMessage(context, "Couldn't delete the task.")
                                        }
                                    }
                                }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete task",
                                        tint = Color(0xFF8B8499)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } // End of the screen Column

        FloatingActionButton(
            onClick = {
                if (!isProcessing) {
                    microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
            containerColor = Color(0xFF9B8ACB),
            contentColor = Color.White,
            shape = CircleShape
        ) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = "Tap to speak",
                modifier = Modifier.size(28.dp)
            )
        }
    } // End of the screen Box

    if (showListeningDialog) {
        VoiceListeningDialog(
            text = recognizedSpeech,
            isListening = isListening,
            themeColor = Color(0xFF9B8ACB)
        )
    }

    if (isProcessing) {
        AiLoadingDialog(
            themeColor = Color(0xFF9B8ACB),
            message = "Understanding your task..."
        )
    }
}

// GROCERY SCREEN

@Composable
fun GroceryScreen() {
    val context = LocalContext.current
    val database = remember { TaskDatabase.getDatabase(context) }
    val taskDao = remember { database.taskDao() }
    val coroutineScope = rememberCoroutineScope()
    val tasks by taskDao.getAllTasks().collectAsState(initial = emptyList())
    val groceryListState = rememberLazyListState()

    // When a new item is added (highest id changes), jump to the top so it is visible.
    LaunchedEffect(tasks.maxOfOrNull { it.id }) {
        if (tasks.isNotEmpty()) groceryListState.animateScrollToItem(0)
    }

    var manualGroceryText by remember { mutableStateOf("") }
    var isListening by remember { mutableStateOf(false) }
    var showListeningDialog by remember { mutableStateOf(false) }
    var recognizedSpeech by remember { mutableStateOf("") }
    var isProcessing by remember { mutableStateOf(false) }

    fun handleVoiceCommand(command: String) {
        if (isProcessing) return
        val voiceText = command.trim()
        if (voiceText.isBlank()) {
            showMessage(context, "No item detected. Please try again.")
            return
        }

        coroutineScope.launch {
            try {
                when (detectLocalVoiceAction(voiceText)) {
                    LocalVoiceAction.COMPLETE -> {
                        val matchingItems = tasks.filter { commandMentionsItem(voiceText, it.text) }
                        if (matchingItems.isEmpty()) {
                            showMessage(context, "Couldn't find a matching grocery in that sentence.")
                        } else {
                            var completedCount = 0
                            matchingItems.filterNot { it.isDone }.forEach { item ->
                                taskDao.updateTask(item.copy(isDone = true))
                                completedCount++
                            }
                            if (completedCount > 0) {
                                groceryListState.animateScrollToItem(0)
                                showMessage(context, "$completedCount grocery item(s) completed.")
                            } else {
                                showMessage(context, "The matching grocery item(s) are already completed.")
                            }
                        }
                        return@launch
                    }

                    LocalVoiceAction.DELETE -> {
                        val matchingItems = tasks.filter { commandMentionsItem(voiceText, it.text) }
                        if (matchingItems.isEmpty()) {
                            showMessage(context, "Couldn't find a matching grocery in that sentence.")
                        } else {
                            matchingItems.forEach { taskDao.deleteTask(it) }
                            showMessage(context, "${matchingItems.size} grocery item(s) deleted.")
                        }
                        return@launch
                    }

                    LocalVoiceAction.NONE -> Unit
                }

                // All other requests, including adding and editing, go to the AI model.
                val requestText = voiceText

                val prompt = """
                    You are a grocery list assistant.
                    Extract grocery items explicitly mentioned by the user.
                    Return ONLY valid JSON in this format:
                    {
                      "items": [
                        {
                          "name": "Example grocery item",
                          "quantity": ""
                        }
                      ]
                    }
                    Rules:
                    - Include only grocery items explicitly mentioned.
                    - Extract every grocery item mentioned.
                    - Preserve the quantity if mentioned.
                    - Use an empty string if quantity is not mentioned.
                    - Never add milk, eggs, bread, or any other example item unless the user actually mentions it.
                    - Never invent grocery items or quantities.
                    - If no grocery item is mentioned, return {"items": []}.
                    - Do not include explanations or Markdown.
                    User request: $requestText
                """.trimIndent()

                isProcessing = true
                val aiResponse = try {
                    withTimeout(30_000) { GemmaClient.ask(prompt) }
                } catch (e: TimeoutCancellationException) {
                    showMessage(context, "The AI is taking too long. Please try again.")
                    return@launch
                } catch (e: Exception) {
                    showMessage(context, "Unable to connect to AI. Please try again.")
                    return@launch
                }

                val jsonArray = try {
                    extractJsonObject(aiResponse).optJSONArray("items")
                        ?: throw IllegalStateException("Items field missing")
                } catch (e: Exception) {
                    showMessage(context, "Couldn't understand the grocery items. Please try again.")
                    return@launch
                }

                val extractedNames = mutableSetOf<String>()
                val validItems = mutableListOf<TaskEntity>()
                for (i in 0 until jsonArray.length()) {
                    val item = jsonArray.optJSONObject(i) ?: continue
                    val name = item.optString("name", "").trim()
                    val quantityText = item.optString("quantity", "").trim()
                    if (name.isBlank() || !extractedNames.add(name.lowercase())) continue
                    if (tasks.any { it.text.equals(name, ignoreCase = true) }) continue
                    validItems.add(
                        TaskEntity(
                            id = 0,
                            text = name,
                            isDone = false,
                            quantity = quantityText.takeUnless {
                                it.isBlank() || it.equals("null", ignoreCase = true)
                            }
                        )
                    )
                }

                if (validItems.isEmpty()) {
                    if (extractedNames.isNotEmpty()) showMessage(context, "No new groceries to add.")
                    else showMessage(context, "No item detected. Please try again.")
                    return@launch
                }

                validItems.forEach { taskDao.insertTask(it) }
                showMessage(context, "Added ${validItems.size} grocery item(s).")
            } catch (e: Exception) {
                showMessage(context, "Something went wrong. Please try again.")
            } finally {
                isProcessing = false
            }
        }
    }

    val speechRecognizer = rememberVoxSpeechRecognizer(
        onPartialText = { recognizedSpeech = it },
        onFinalText = { finalText ->
            recognizedSpeech = finalText
            isListening = false
            showListeningDialog = false
            handleVoiceCommand(finalText)
            recognizedSpeech = ""
        },
        onError = { message ->
            isListening = false
            showListeningDialog = false
            recognizedSpeech = ""
            showMessage(context, message)
        }
    )

    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            recognizedSpeech = ""
            showListeningDialog = true
            isListening = true
            try {
                speechRecognizer?.startListening(createInAppSpeechIntent())
                    ?: run {
                        isListening = false
                        showListeningDialog = false
                        showMessage(context, "Voice recognition isn't available on this device.")
                    }
            } catch (e: Exception) {
                isListening = false
                showListeningDialog = false
                showMessage(context, "Unable to start voice recognition.")
            }
        } else showMessage(context, "Please allow microphone access to use voice input.")
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = manualGroceryText,
                    onValueChange = { manualGroceryText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Type a grocery item...") },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = "Edit grocery item",
                            tint = Color(0xFF237C49)
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        val text = manualGroceryText.trim()
                        if (text.isNotBlank()) {
                            handleVoiceCommand(text)
                            manualGroceryText = ""
                        } else {
                            showMessage(context, "Please type a grocery item first.")
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    enabled = !isProcessing,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5E9D79)),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)
                ) { Text("OK") }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text("Items (${tasks.size})", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(6.dp))

            if (tasks.size > 3) {
                Text(
                    "↓  Swipe up to see more items",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF5E9D79)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (tasks.isEmpty()) {
                Text(
                    "No groceries yet. Type an item above or tap the mic.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Gray
                )
            } else {
                LazyColumn(
                    state = groceryListState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = tasks.sortedWith(compareBy<TaskEntity> { it.isDone }.thenByDescending { it.id }),
                        key = { it.id }
                    ) { task ->

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = tween(450),
                                    fadeOutSpec = tween(250),
                                    placementSpec = spring()
                                ),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = Color(0xFFF3F7F4)
                            ),
                            elevation = CardDefaults.cardElevation(
                                defaultElevation = 1.dp
                            )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = task.isDone,
                                    onCheckedChange = { checked ->
                                        coroutineScope.launch {
                                            try {
                                                taskDao.updateTask(task.copy(isDone = checked))
                                                if (checked) {
                                                    groceryListState.animateScrollToItem(0)
                                                }
                                            } catch (e: Exception) {
                                                showMessage(context, "Couldn't update the grocery.")
                                            }
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = Color(0xFF5E9D79))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = task.text,
                                        style = if (task.isDone) {
                                            MaterialTheme.typography.bodyLarge.copy(
                                                textDecoration = TextDecoration.LineThrough,
                                                color = Color.Gray
                                            )
                                        } else MaterialTheme.typography.bodyLarge
                                    )
                                    if (!task.quantity.isNullOrBlank()) {
                                        Text(
                                            task.quantity,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.Gray
                                        )
                                    }
                                }
                                IconButton(onClick = {
                                    coroutineScope.launch {
                                        try {
                                            taskDao.deleteTask(task)
                                        } catch (e: Exception) {
                                            showMessage(context, "Couldn't delete the grocery.")
                                        }
                                    }
                                }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete grocery",
                                        tint = Color.Gray
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } // End of the screen Column

        FloatingActionButton(
            onClick = {
                if (!isProcessing) {
                    microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
            containerColor = Color(0xFF5E9D79),
            contentColor = Color.White,
            shape = CircleShape
        ) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = "Tap to speak",
                modifier = Modifier.size(28.dp)
            )
        }
    } // End of the screen Box

    if (showListeningDialog) {
        VoiceListeningDialog(
            text = recognizedSpeech,
            isListening = isListening,
            themeColor = Color(0xFF5E9D79)
        )
    }

    if (isProcessing) {
        AiLoadingDialog(
            themeColor = Color(0xFF5E9D79),
            message = "Adding your items..."
        )
    }
}

// HOME SCREEN

@Composable
fun HomeScreen() {
    var selectedScreen by remember { mutableStateOf("home") }

    when (selectedScreen) {
        "home" -> {
            Column(
                modifier = Modifier.fillMaxSize().padding(20.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "VoxTask",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Color(0xFF237C49)
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text("Hello! 👋", style = MaterialTheme.typography.headlineMedium)
                Text("What would you like to do?", style = MaterialTheme.typography.headlineSmall)
                Spacer(modifier = Modifier.height(12.dp))
                Text("Your everyday tasks, made easier with your voice.")
                Spacer(modifier = Modifier.height(32.dp))
                Button(
                    onClick = { selectedScreen = "grocery" },
                    modifier = Modifier.fillMaxWidth().height(110.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF237C49))
                ) {
                    Column(horizontalAlignment = Alignment.Start) {
                        Text("🛒  Grocery List", style = MaterialTheme.typography.titleLarge)
                        Text("Everything you need to buy")
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = { selectedScreen = "todo" },
                    modifier = Modifier.fillMaxWidth().height(110.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4E55B5))
                ) {
                    Column(horizontalAlignment = Alignment.Start) {
                        Text("📋  To-Do List", style = MaterialTheme.typography.titleLarge)
                        Text("Your plans and reminders")
                    }
                }
            }
        }

        "grocery" -> {
            Column(modifier = Modifier.fillMaxSize()) {
                TextButton(
                    onClick = { selectedScreen = "home" },
                    colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF237C49))
                ) {
                    Text("← Back to Home")
                }
                GroceryScreen()
            }
        }

        "todo" -> {
            Column(modifier = Modifier.fillMaxSize()) {
                TextButton(onClick = { selectedScreen = "home" }) {
                    Text("← Back to Home")
                }
                TodoScreen()
            }
        }
    }
}