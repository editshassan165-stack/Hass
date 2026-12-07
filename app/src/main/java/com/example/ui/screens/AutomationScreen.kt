package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.JobStatus
import com.example.data.model.PipelineProgressState
import com.example.data.model.ProjectStatus
import com.example.data.model.ScheduledJob
import com.example.data.model.UserStudioProfile
import com.example.data.model.VideoProject
import com.example.ui.components.GlowSurfaceCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CharcoalSurfaceVariant
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanHighlight
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.OutlineGlow
import com.example.ui.theme.SoftGray
import com.example.ui.theme.VioletAccent
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val TIMEZONES = listOf("Asia/Karachi", "UTC", "Asia/Dubai", "Europe/London", "America/New_York")
private val DAYS_OF_WEEK = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AutomationScreen(
    profile: UserStudioProfile?,
    projects: List<VideoProject>,
    jobs: List<ScheduledJob>,
    pipelineState: PipelineProgressState,
    onToggleAutoMode: (Boolean) -> Unit,
    onSetPaused: (Boolean) -> Unit,
    onStopAllJobs: () -> Unit,
    onGenerateNextAutoVideo: () -> Unit,
    onUploadNow: (VideoProject) -> Unit,
    onScheduleUpload: (VideoProject, Long, String) -> Unit,
    onUpdateJobTime: (ScheduledJob, Long) -> Unit,
    onCancelJob: (ScheduledJob) -> Unit,
    onUpdateScheduleSettings: (String, Long, List<String>) -> Unit,
    onGoToReview: (VideoProject) -> Unit
) {
    val firstApproved = profile?.firstVideoApproved == true
    val autoEnabled = profile?.autoModeEnabled == true
    val paused = profile?.automationPaused == true

    val schedulableProjects = projects.filter {
        !it.videoLocalPath.isNullOrBlank() &&
            File(it.videoLocalPath).exists() &&
            it.status != ProjectStatus.UPLOADED.name
    }
    var selectedProjectId by remember(schedulableProjects) {
        mutableStateOf(schedulableProjects.firstOrNull()?.id)
    }
    val selectedProject = schedulableProjects.firstOrNull { it.id == selectedProjectId }
        ?: schedulableProjects.firstOrNull()

    var selectedTimezone by remember(profile?.defaultTimezone) {
        mutableStateOf(profile?.defaultTimezone ?: "Asia/Karachi")
    }
    var dailyLimit by remember(profile?.dailyUploadLimit) {
        mutableLongStateOf(profile?.dailyUploadLimit ?: 2L)
    }
    var selectedDays by remember(profile?.selectedDays) {
        mutableStateOf(profile?.selectedDays ?: listOf("MON", "WED", "FRI"))
    }

    // Default schedule timestamp: 1 hour from now
    var scheduledMillis by remember {
        mutableLongStateOf(System.currentTimeMillis() + 3_600_000L)
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var editingJob by remember { mutableStateOf<ScheduledJob?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepNavyBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "AUTOMATION & UPLOAD QUEUE",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Manage hands-free Short generation, pause/resume controls, and persistent WorkManager upload schedules.",
                style = MaterialTheme.typography.bodySmall,
                color = SoftGray
            )
        }

        // Master Auto Mode Control Card
        item {
            GlowSurfaceCard(accentColor = if (autoEnabled && !paused) EmeraldSuccess else AmberWarning) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = if (firstApproved) Icons.Default.AutoMode else Icons.Default.Lock,
                                contentDescription = "Auto Mode status",
                                tint = if (firstApproved) CyanHighlight else AmberWarning
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "AUTO MODE ENGINE",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when {
                                        !firstApproved -> "Locked until first video is reviewed & approved"
                                        paused -> "Paused by owner or error safeguard"
                                        autoEnabled -> "Active — auto production & publishing unlocked"
                                        else -> "Ready — toggle ON for automatic mode"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (!firstApproved || paused) AmberWarning else SoftGray
                                )
                            }
                        }
                        Switch(
                            checked = autoEnabled,
                            onCheckedChange = { onToggleAutoMode(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = DeepNavyBg,
                                checkedTrackColor = EmeraldSuccess
                            ),
                            modifier = Modifier.testTag("auto_mode_switch")
                        )
                    }

                    if (!firstApproved) {
                        val waiting = projects.firstOrNull { it.status == ProjectStatus.READY_FOR_REVIEW.name }
                            ?: projects.firstOrNull()
                        if (waiting != null) {
                            OutlinedButton(
                                onClick = { onGoToReview(waiting) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Open First Video for Owner Approval")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onSetPaused(!paused) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (paused) EmeraldSuccess else AmberWarning,
                                contentColor = DeepNavyBg
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pause_resume_button")
                        ) {
                            Icon(if (paused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (paused) "Resume" else "Pause", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onStopAllJobs,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralError),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("stop_all_jobs_button")
                        ) {
                            Icon(Icons.Default.StopCircle, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Stop All Jobs")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onGenerateNextAutoVideo,
                            enabled = firstApproved && !pipelineState.running,
                            colors = ButtonDefaults.buttonColors(containerColor = VioletAccent, contentColor = Color.White),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("generate_next_auto_button")
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Generate Next")
                        }
                        Button(
                            onClick = { selectedProject?.let(onUploadNow) },
                            enabled = selectedProject != null && firstApproved,
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("automation_upload_now_button")
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Upload Now")
                        }
                    }
                }
            }
        }

        // Schedule Video Card
        item {
            GlowSurfaceCard(accentColor = ElectricBlue) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("SCHEDULE YOUTUBE UPLOAD", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                    if (schedulableProjects.isEmpty()) {
                        Text(
                            text = "No rendered unuploaded MP4 videos available to schedule yet. Create and render a video first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SoftGray
                        )
                    } else {
                        Text("Select Video", style = MaterialTheme.typography.titleSmall, color = SoftGray)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            schedulableProjects.forEach { proj ->
                                FilterChip(
                                    selected = selectedProject?.id == proj.id,
                                    onClick = { selectedProjectId = proj.id },
                                    label = { Text(proj.title.take(22), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    editingJob = null
                                    showDatePicker = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pick_date_button")
                            ) {
                                Icon(Icons.Default.EditCalendar, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(formatDateOnly(scheduledMillis, selectedTimezone))
                            }
                            OutlinedButton(
                                onClick = {
                                    editingJob = null
                                    showTimePicker = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pick_time_button")
                            ) {
                                Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(formatTimeOnly(scheduledMillis, selectedTimezone))
                            }
                        }

                        Text("Timezone", style = MaterialTheme.typography.titleSmall, color = SoftGray)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TIMEZONES.forEach { tz ->
                                FilterChip(
                                    selected = selectedTimezone == tz,
                                    onClick = { selectedTimezone = tz },
                                    label = { Text(tz) }
                                )
                            }
                        }

                        Button(
                            onClick = {
                                selectedProject?.let { proj ->
                                    onScheduleUpload(proj, scheduledMillis, selectedTimezone)
                                }
                            },
                            enabled = selectedProject != null && firstApproved,
                            colors = ButtonDefaults.buttonColors(containerColor = CyanHighlight, contentColor = DeepNavyBg),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("schedule_upload_button")
                        ) {
                            Icon(Icons.Default.Schedule, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (firstApproved) "Schedule Upload in Persistent Queue" else "Approve First Video to Schedule",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Recurring Cadence Preferences
        item {
            GlowSurfaceCard(accentColor = VioletAccent) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("DAILY CADENCE & ACTIVE DAYS", style = MaterialTheme.typography.labelMedium, color = CyanHighlight)
                    Text("Daily Upload Limit: $dailyLimit video(s)/day", style = MaterialTheme.typography.bodySmall, color = SoftGray)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1L, 2L, 3L, 4L).forEach { cnt ->
                            FilterChip(
                                selected = dailyLimit == cnt,
                                onClick = { dailyLimit = cnt },
                                label = { Text("${cnt}/day") }
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DAYS_OF_WEEK.forEach { day ->
                            val active = day in selectedDays
                            FilterChip(
                                selected = active,
                                onClick = {
                                    selectedDays = if (active) selectedDays - day else selectedDays + day
                                },
                                label = { Text(day) }
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { onUpdateScheduleSettings(selectedTimezone, dailyLimit, selectedDays) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Automation Cadence")
                    }
                }
            }
        }

        // Scheduled Jobs Queue List
        item {
            Text(
                text = "SCHEDULED QUEUE (${jobs.size})",
                style = MaterialTheme.typography.labelMedium,
                color = SoftGray
            )
        }
        if (jobs.isEmpty()) {
            item {
                GlowSurfaceCard {
                    Text(
                        text = "No scheduled uploads in queue yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SoftGray
                    )
                }
            }
        } else {
            items(jobs, key = { it.id }) { job ->
                val status = JobStatus.fromRaw(job.status)
                val pillColor = when (status) {
                    JobStatus.COMPLETED -> EmeraldSuccess
                    JobStatus.PENDING, JobStatus.RUNNING -> CyanHighlight
                    JobStatus.FAILED -> CoralError
                    JobStatus.CANCELLED -> AmberWarning
                }
                GlowSurfaceCard(accentColor = pillColor) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = job.projectTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatFullDateTime(job.scheduledAtMillis, job.timezone)} (${job.timezone})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SoftGray
                                )
                            }
                            StatusPill(label = status.label.uppercase(), color = pillColor)
                        }

                        if (!job.lastError.isNullOrBlank()) {
                            Text(
                                text = job.lastError,
                                style = MaterialTheme.typography.bodySmall,
                                color = CoralError
                            )
                        }

                        if (status == JobStatus.PENDING || status == JobStatus.FAILED) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        editingJob = job
                                        scheduledMillis = job.scheduledAtMillis.coerceAtLeast(System.currentTimeMillis() + 600_000L)
                                        showDatePicker = true
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Edit Time")
                                }
                                OutlinedButton(
                                    onClick = { onCancelJob(job) },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralError),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("cancel_job_${job.id}")
                                ) {
                                    Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = scheduledMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val pickedDate = datePickerState.selectedDateMillis ?: scheduledMillis
                        scheduledMillis = mergeDatePart(pickedDate, scheduledMillis, selectedTimezone)
                        showDatePicker = false
                        showTimePicker = true
                    }
                ) {
                    Text("Next: Time")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        val cal = Calendar.getInstance(TimeZone.getTimeZone(selectedTimezone)).apply {
            timeInMillis = scheduledMillis
        }
        val timePickerState = rememberTimePickerState(
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE),
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Select Publish Time ($selectedTimezone)") },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val updated = Calendar.getInstance(TimeZone.getTimeZone(selectedTimezone)).apply {
                            timeInMillis = scheduledMillis
                            set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                            set(Calendar.MINUTE, timePickerState.minute)
                            set(Calendar.SECOND, 0)
                        }.timeInMillis
                        scheduledMillis = updated
                        showTimePicker = false
                        editingJob?.let { job ->
                            onUpdateJobTime(job, updated)
                            editingJob = null
                        }
                    }
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            }
        )
    }
}

private fun mergeDatePart(newDateUtcMillis: Long, currentMillis: Long, tzId: String): Long {
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = newDateUtcMillis }
    val targetCal = Calendar.getInstance(TimeZone.getTimeZone(tzId)).apply {
        timeInMillis = currentMillis
        set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
        set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
    }
    return targetCal.timeInMillis
}

private fun formatDateOnly(millis: Long, tzId: String): String {
    val sdf = SimpleDateFormat("MMM dd, yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone(tzId) }
    return sdf.format(Date(millis))
}

private fun formatTimeOnly(millis: Long, tzId: String): String {
    val sdf = SimpleDateFormat("hh:mm a", Locale.US).apply { timeZone = TimeZone.getTimeZone(tzId) }
    return sdf.format(Date(millis))
}

private fun formatFullDateTime(millis: Long, tzId: String): String {
    val sdf = SimpleDateFormat("MMM dd, hh:mm a", Locale.US).apply { timeZone = TimeZone.getTimeZone(tzId) }
    return sdf.format(Date(millis))
}
