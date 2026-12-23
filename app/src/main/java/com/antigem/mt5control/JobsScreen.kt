package com.antigem.mt5control

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun JobsScreen(
    sharedFolderName: String?,
    onGoToSetup: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val mt = MaterialTheme.mtColors
    val jobsState by JobManager.state.collectAsState()

    DisposableEffect(Unit) {
        JobManager.startPolling(context)
        onDispose { JobManager.stopPolling() }
    }

    val selectedJob = jobsState.jobs.firstOrNull { it.id == jobsState.selectedJobId } ?: jobsState.jobs.firstOrNull()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "JOBS",
                        style = MtType.labelEyebrow,
                        color = CrimsonPalette.TextMuted,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Strategy Lab",
                        style = MtType.headlineLg,
                        color = CrimsonPalette.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Backtest, compile and job queue. Full bots hub is on the Bots tab.",
                        style = MtType.bodySm,
                        color = CrimsonPalette.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (sharedFolderName.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CrimsonPalette.Ink2,
                        border = BorderStroke(1.dp, CrimsonPalette.Hairline),
                    ) {
                        Text(
                            text = "SETUP",
                            style = MtType.numericXs,
                            color = CrimsonPalette.TextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            maxLines = 1,
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CrimsonPalette.Ink2,
                        border = BorderStroke(1.dp, CrimsonPalette.Hairline),
                    ) {
                        Text(
                            text = "MT5CTL",
                            style = MtType.numericXs,
                            color = CrimsonPalette.TextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Active job banner
        if (selectedJob != null) {
            item {
                ActiveJobBanner(
                    job = selectedJob,
                    onWatchVisual = {
                        if (!RuntimeManager.launchVisualBacktest(context)) {
                            onGoToSetup()
                            onShowMessage("Initialize Wine/Box64 runtime first")
                        }
                    },
                    onInspect = { /* queue visible below */ },
                )
            }
        }

        // Backtest results
        if (selectedJob?.report != null) {
            item {
                BacktestResultsCard(
                    job = selectedJob,
                    report = selectedJob.report,
                )
            }
        }

        // Compile log
        if (selectedJob != null && (
                selectedJob.compileLogLines.isNotEmpty() ||
                    selectedJob.compileErrors.isNotEmpty() ||
                    selectedJob.compileWarnings.isNotEmpty() ||
                    selectedJob.ex5Path.isNotBlank() ||
                    (selectedJob.stage == "compile" && selectedJob.state == JobState.ERROR)
            )
        ) {
            item {
                CompileLogCard(job = selectedJob)
            }
        }

        // Job queue
        item {
            SectionHeader(
                title = "Job queue",
                eyebrow = "RECENT JOBS",
                count = "${jobsState.jobs.size}",
            )
        }
        item {
            if (jobsState.jobs.isEmpty()) {
                EmptyState(
                    title = "No jobs yet",
                    subtitle = "Compile an expert or run a backtest from the Bots tab to see live progress here.",
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CrimsonPalette.Ink2)
                        .border(1.dp, CrimsonPalette.Hairline, RoundedCornerShape(12.dp)),
                ) {
                    jobsState.jobs.forEachIndexed { idx, job ->
                        JobQueueRow(
                            job = job,
                            selected = job.id == selectedJob?.id,
                            onClick = { JobManager.selectJob(job.id) },
                        )
                        if (idx < jobsState.jobs.lastIndex) {
                            HorizontalDivider(color = CrimsonPalette.Hairline, modifier = Modifier.padding(vertical = 8.dp))
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(4.dp)) }
    }
}
