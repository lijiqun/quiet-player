package com.quietplayer.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quietplayer.android.model.PlaybackUiState
import com.quietplayer.android.model.SleepTimerMode
import com.quietplayer.android.model.formatCountdownSeconds
import com.quietplayer.android.model.formatDurationMs
import com.quietplayer.android.ui.components.CrescentMoonIcon
import com.quietplayer.android.ui.components.WaveformIcon
import com.quietplayer.android.ui.theme.QpColors

@Composable
fun MiniPlayerBar(
    playbackState: PlaybackUiState,
    onTogglePlayPause: () -> Unit,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playbackState.currentTrack ?: return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 10.dp,
                shape = RoundedCornerShape(18.dp),
                ambientColor = QpColors.TextPrimary.copy(alpha = 0.12f),
                spotColor = QpColors.TextPrimary.copy(alpha = 0.12f)
            )
            .clip(RoundedCornerShape(18.dp))
            .background(QpColors.SurfaceIvory)
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenPlayer)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WaveformIcon(
            modifier = Modifier.size(22.dp),
            color = QpColors.AccentInkBlue
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = track.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = QpColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${formatDurationMs(playbackState.currentPositionMs)} / ${formatDurationMs(playbackState.durationMs)}",
                    fontSize = 12.sp,
                    color = QpColors.TextSecondary
                )

                when (val mode = playbackState.sleepTimerMode) {
                    is SleepTimerMode.AfterEpisodes -> {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(QpColors.AccentAmberTint)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CrescentMoonIcon(
                                modifier = Modifier.size(10.dp),
                                color = QpColors.AccentAmberGold
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "剩 ${mode.remaining} 集",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = QpColors.AccentAmberGold
                            )
                        }
                    }

                    is SleepTimerMode.AfterMinutes -> {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(QpColors.AccentAmberTint)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CrescentMoonIcon(
                                modifier = Modifier.size(10.dp),
                                color = QpColors.AccentAmberGold
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = formatCountdownSeconds(playbackState.sleepRemainingSeconds),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = QpColors.AccentAmberGold
                            )
                        }
                    }

                    SleepTimerMode.Off -> Unit
                }

                if (playbackState.isSleepLocked && !playbackState.isPlaying) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(QpColors.AccentAmberTint)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = QpColors.AccentAmberGold,
                            modifier = Modifier.size(10.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "已锁定",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = QpColors.AccentAmberGold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(QpColors.AccentInkBlue)
                .clickable(onClick = onTogglePlayPause),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playbackState.isPlaying) "暂停" else "播放",
                tint = QpColors.SurfaceIvory,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
