package com.roadwatch.cockpit.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roadwatch.cockpit.search.Destination
import com.roadwatch.cockpit.search.GeocodingConfig
import com.roadwatch.cockpit.search.SearchStatus
import com.roadwatch.cockpit.search.SearchUiState
import com.roadwatch.cockpit.ui.theme.CockpitAmber
import com.roadwatch.cockpit.ui.theme.CockpitBorder
import com.roadwatch.cockpit.ui.theme.CockpitCyan
import com.roadwatch.cockpit.ui.theme.CockpitGreen
import com.roadwatch.cockpit.ui.theme.CockpitNavy
import com.roadwatch.cockpit.ui.theme.CockpitNavyElevated
import com.roadwatch.cockpit.ui.theme.CockpitNavySurface
import com.roadwatch.cockpit.ui.theme.CockpitTextMuted
import com.roadwatch.cockpit.ui.theme.CockpitTextPrimary
import com.roadwatch.cockpit.ui.theme.CockpitTextSecondary
import com.roadwatch.cockpit.ui.theme.ROADWATCH20Theme
import java.util.Locale

@Composable
fun DestinationSearchScreen(
    searchUiState: SearchUiState,
    onBackClick: () -> Unit,
    onQueryChanged: (String) -> Unit,
    onClearQuery: () -> Unit,
    onSubmitSearch: () -> Unit,
    onSelectDestination: (Destination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val performSearch: () -> Unit = {
        keyboardController?.hide()
        onSubmitSearch()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CockpitNavy),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SearchTopBar(
                onBackClick = {
                    keyboardController?.hide()
                    onBackClick()
                },
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth(),
            )

            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = searchUiState.query,
                        onValueChange = onQueryChanged,
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = "Search destination",
                                color = CockpitTextMuted,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            SearchIcon(modifier = Modifier.size(18.dp))
                        },
                        trailingIcon = {
                            if (searchUiState.query.isNotEmpty()) {
                                TextButton(
                                    onClick = onClearQuery,
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                ) {
                                    Text(
                                        text = "✕",
                                        color = CockpitTextSecondary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { performSearch() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = CockpitNavySurface,
                            unfocusedContainerColor = CockpitNavySurface,
                            focusedBorderColor = CockpitCyan,
                            unfocusedBorderColor = CockpitBorder,
                            focusedTextColor = CockpitTextPrimary,
                            unfocusedTextColor = CockpitTextPrimary,
                            cursorColor = CockpitCyan,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester),
                    )

                    Button(
                        onClick = performSearch,
                        enabled = searchUiState.status != SearchStatus.SEARCHING,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CockpitCyan,
                            contentColor = CockpitNavy,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        modifier = Modifier.heightIn(min = 54.dp),
                    ) {
                        Text(
                            text = "Search",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = GeocodingConfig.ATTRIBUTION_TEXT,
                        color = CockpitTextMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (searchUiState.isFromCache && searchUiState.status == SearchStatus.RESULTS) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "CACHED",
                            color = CockpitCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                AnimatedVisibility(visible = searchUiState.status == SearchStatus.SEARCHING) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        LinearProgressIndicator(
                            color = CockpitCyan,
                            trackColor = CockpitNavyElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(50)),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Searching ${GeocodingConfig.PROVIDER_NAME}...",
                            color = CockpitCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 720.dp)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (searchUiState.status) {
                    SearchStatus.IDLE -> {
                        item {
                            SearchInfoStateCard(
                                title = "Search Any Destination",
                                message = "Enter a city, street, address, railway station, hospital, college, or landmark and tap Search.",
                                isWarning = false,
                            )
                        }
                    }

                    SearchStatus.SEARCHING -> {
                        if (searchUiState.results.isNotEmpty()) {
                            items(
                                items = searchUiState.results,
                                key = { it.id },
                            ) { destination ->
                                DestinationResultCard(
                                    destination = destination,
                                    isSelected = searchUiState.selectedDestination?.id == destination.id,
                                    onClick = {
                                        keyboardController?.hide()
                                        onSelectDestination(destination)
                                    },
                                )
                            }
                        }
                    }

                    SearchStatus.EMPTY -> {
                        item {
                            SearchInfoStateCard(
                                title = "No Results Found",
                                message = "No matching places were found for \"${searchUiState.query}\". Try a broader name or include a city or state.",
                                isWarning = true,
                            )
                        }
                    }

                    SearchStatus.ERROR -> {
                        item {
                            SearchInfoStateCard(
                                title = "Search Error",
                                message = searchUiState.errorMessage ?: "Unable to search right now.",
                                isWarning = true,
                                retryAction = performSearch,
                            )
                        }
                    }

                    SearchStatus.RESULTS -> {
                        items(
                            items = searchUiState.results,
                            key = { it.id },
                        ) { destination ->
                            DestinationResultCard(
                                destination = destination,
                                isSelected = searchUiState.selectedDestination?.id == destination.id,
                                onClick = {
                                    keyboardController?.hide()
                                    onSelectDestination(destination)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchTopBar(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        OutlinedButton(
            onClick = onBackClick,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, CockpitBorder),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = CockpitNavySurface,
                contentColor = CockpitCyan,
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier.heightIn(min = 42.dp),
        ) {
            Text(
                text = "← Back",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "Destination Search",
                color = CockpitTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "EXPLICIT SEARCH • NOMINATIM",
                color = CockpitCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp,
            )
        }
    }
}

@Composable
private fun DestinationResultCard(
    destination: Destination,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor = if (isSelected) CockpitGreen else CockpitBorder
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CockpitNavySurface)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = destination.title,
                color = CockpitTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
            )

            destination.categoryLabel?.let { label ->
                Surface(
                    color = CockpitCyan.copy(alpha = 0.13f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, CockpitCyan.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = label,
                        color = CockpitCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = destination.fullAddress,
            color = CockpitTextSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = String.format(
                Locale.US,
                "Coordinates: %.5f°, %.5f°",
                destination.latitude,
                destination.longitude,
            ),
            color = CockpitTextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun SearchInfoStateCard(
    title: String,
    message: String,
    isWarning: Boolean,
    retryAction: (() -> Unit)? = null,
) {
    val accent = if (isWarning) CockpitAmber else CockpitCyan
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CockpitNavySurface, RoundedCornerShape(16.dp))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            color = accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = message,
            color = CockpitTextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
        )
        if (retryAction != null) {
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedButton(
                onClick = retryAction,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CockpitAmber),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CockpitAmber),
                modifier = Modifier.heightIn(min = 42.dp),
            ) {
                Text(
                    text = "Retry Search",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun SearchIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawCircle(
            color = CockpitCyan,
            radius = w * 0.30f,
            center = Offset(w * 0.42f, h * 0.42f),
            style = Stroke(width = w * 0.12f),
        )
        drawLine(
            color = CockpitCyan,
            start = Offset(w * 0.64f, h * 0.64f),
            end = Offset(w * 0.88f, h * 0.88f),
            strokeWidth = w * 0.13f,
            cap = StrokeCap.Round,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B1421)
@Composable
private fun DestinationSearchScreenPreview() {
    ROADWATCH20Theme {
        DestinationSearchScreen(
            searchUiState = SearchUiState(
                query = "Chennai Central",
                status = SearchStatus.RESULTS,
                results = listOf(
                    Destination(
                        id = "1",
                        title = "Puratchi Thalaivar Dr. M.G. Ramachandran Central Railway Station",
                        fullAddress = "Kannappar Thidal, Periyamet, Chennai, Tamil Nadu, 600003, India",
                        latitude = 13.08268,
                        longitude = 80.27072,
                        categoryLabel = "Station",
                    ),
                ),
            ),
            onBackClick = {},
            onQueryChanged = {},
            onClearQuery = {},
            onSubmitSearch = {},
            onSelectDestination = {},
        )
    }
}
