package com.roadwatch.cockpit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.roadwatch.cockpit.cloud.CloudHazardUiState
import com.roadwatch.cockpit.cloud.CloudSyncStatus
import com.roadwatch.cockpit.ui.theme.CockpitAmber
import com.roadwatch.cockpit.ui.theme.CockpitBorder
import com.roadwatch.cockpit.ui.theme.CockpitCyan
import com.roadwatch.cockpit.ui.theme.CockpitGreen
import com.roadwatch.cockpit.ui.theme.CockpitNavy
import com.roadwatch.cockpit.ui.theme.CockpitNavyElevated
import com.roadwatch.cockpit.ui.theme.CockpitNavySurface
import com.roadwatch.cockpit.ui.theme.CockpitRed
import com.roadwatch.cockpit.ui.theme.CockpitTextMuted
import com.roadwatch.cockpit.ui.theme.CockpitTextPrimary
import com.roadwatch.cockpit.ui.theme.CockpitTextSecondary

@Composable
fun AwsCloudStatusChip(
    cloudUiState: CloudHazardUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accentColor = when (cloudUiState.syncStatus) {
        CloudSyncStatus.S3_CONNECTED -> CockpitGreen
        CloudSyncStatus.SYNCING -> CockpitCyan
        CloudSyncStatus.SAMPLE_FALLBACK,
        CloudSyncStatus.CACHED_OFFLINE,
        -> CockpitCyan
        CloudSyncStatus.ERROR -> CockpitAmber
    }
    val label = when (cloudUiState.syncStatus) {
        CloudSyncStatus.S3_CONNECTED -> "AWS S3 (${cloudUiState.totalCloudHazards})"
        CloudSyncStatus.SYNCING -> "Syncing S3..."
        CloudSyncStatus.CACHED_OFFLINE -> "S3 Cached (${cloudUiState.totalCloudHazards})"
        CloudSyncStatus.SAMPLE_FALLBACK -> "CBE Sample (${cloudUiState.totalCloudHazards})"
        CloudSyncStatus.ERROR -> "S3 Error • CBE (${cloudUiState.totalCloudHazards})"
    }

    Surface(
        color = accentColor.copy(alpha = 0.14f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                color = accentColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun AwsCloudConfigDialog(
    cloudUiState: CloudHazardUiState,
    canSimulateSensorAtLocation: Boolean,
    onDismiss: () -> Unit,
    onSaveAndSync: (s3Url: String, lambdaUrl: String) -> Unit,
    onLoadCoimbatoreSample: () -> Unit,
    onSimulateSensorPothole: () -> Unit,
) {
    var s3Url by remember(cloudUiState.s3HazardsUrl) { mutableStateOf(cloudUiState.s3HazardsUrl) }
    var lambdaUrl by remember(cloudUiState.lambdaUploadUrl) { mutableStateOf(cloudUiState.lambdaUploadUrl) }

    val statusColor = when (cloudUiState.syncStatus) {
        CloudSyncStatus.S3_CONNECTED -> CockpitGreen
        CloudSyncStatus.SYNCING -> CockpitCyan
        CloudSyncStatus.ERROR -> CockpitRed
        else -> CockpitCyan
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CockpitNavySurface, RoundedCornerShape(16.dp))
                .border(1.2.dp, CockpitCyan.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AWS S3 Pothole Cloud",
                        color = CockpitTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = "Serverless Cloud Sync • Coimbatore Demo",
                        color = CockpitCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Surface(
                    color = CockpitNavyElevated,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, CockpitBorder),
                    modifier = Modifier.clickable(onClick = onDismiss),
                ) {
                    Text(
                        text = "Close",
                        color = CockpitTextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                color = statusColor.copy(alpha = 0.12f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = "Status: ${cloudUiState.syncStatus.displayLabel} (${cloudUiState.totalCloudHazards} potholes)",
                        color = statusColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = cloudUiState.statusMessage,
                        color = CockpitTextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "AWS S3 JSON Object URL (GET)",
                color = CockpitTextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedTextField(
                value = s3Url,
                onValueChange = { s3Url = it },
                singleLine = true,
                placeholder = {
                    Text(
                        text = "https://your-bucket.s3.amazonaws.com/hazard.json",
                        color = CockpitTextMuted,
                        fontSize = 11.5.sp,
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = CockpitNavy,
                    unfocusedContainerColor = CockpitNavy,
                    focusedBorderColor = CockpitCyan,
                    unfocusedBorderColor = CockpitBorder,
                    focusedTextColor = CockpitTextPrimary,
                    unfocusedTextColor = CockpitTextPrimary,
                    cursorColor = CockpitCyan,
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Optional Sensor Upload Lambda URL (POST)",
                color = CockpitTextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedTextField(
                value = lambdaUrl,
                onValueChange = { lambdaUrl = it },
                singleLine = true,
                placeholder = {
                    Text(
                        text = "https://xxxx.lambda-url.us-east-1.on.aws/",
                        color = CockpitTextMuted,
                        fontSize = 11.5.sp,
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = CockpitNavy,
                    unfocusedContainerColor = CockpitNavy,
                    focusedBorderColor = CockpitCyan,
                    unfocusedBorderColor = CockpitBorder,
                    focusedTextColor = CockpitTextPrimary,
                    unfocusedTextColor = CockpitTextPrimary,
                    cursorColor = CockpitCyan,
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = { onSaveAndSync(s3Url, lambdaUrl) },
                enabled = cloudUiState.syncStatus != CloudSyncStatus.SYNCING,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CockpitCyan,
                    contentColor = CockpitNavy,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp),
            ) {
                Text(
                    text = if (cloudUiState.syncStatus == CloudSyncStatus.SYNCING) {
                        "Syncing AWS S3..."
                    } else {
                        "Save & Sync AWS S3 Now"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onLoadCoimbatoreSample,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CockpitCyan.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CockpitNavyElevated,
                        contentColor = CockpitCyan,
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp),
                ) {
                    Text(
                        text = "Reset CBE Sample",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OutlinedButton(
                    onClick = onSimulateSensorPothole,
                    enabled = canSimulateSensorAtLocation && !cloudUiState.isUploadingReport,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (canSimulateSensorAtLocation) CockpitAmber.copy(alpha = 0.8f) else CockpitBorder,
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CockpitNavyElevated,
                        contentColor = CockpitAmber,
                        disabledContentColor = CockpitTextMuted,
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp),
                ) {
                    Text(
                        text = "Sim Sensor Pothole",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
