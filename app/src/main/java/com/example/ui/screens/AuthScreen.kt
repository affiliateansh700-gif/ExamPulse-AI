package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import com.example.ui.icons.AppIcons
import com.example.ui.icons.CloudQueueOutlined
import com.example.ui.icons.Devices
import com.example.ui.icons.Sync
import com.example.ui.icons.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.auth.AuthSessionState
import com.example.ui.components.AutoSizeText
import com.example.ui.components.ErrorBanner
import com.example.ui.components.ExamPulseWaveLogo
import com.example.ui.components.ExamPulseWordmark
import com.example.ui.components.GlowingGradientCard
import com.example.ui.components.GoogleGLogoBadge
import com.example.ui.components.cosmicBackground
import com.example.ui.components.rememberNeonBorderBrush
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VividPurple
import com.example.ui.theme.WeakAmber
import com.example.ui.theme.WeakAmberContainer

@Composable
fun AuthScreen(
    state: AuthSessionState.SignedOut,
    onGoogleSignIn: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val badgeBorderBrush = rememberNeonBorderBrush()
    val ctaGradientBrush = remember {
        Brush.horizontalGradient(
            listOf(
                PulseCyan,
                NeonBlue,
                VividPurple
            )
        )
    }
    val ctaBorderBrush = remember {
        Brush.horizontalGradient(
            listOf(
                Color.White.copy(alpha = 0.72f),
                PulseCyan.copy(alpha = 0.9f),
                VividPurple.copy(alpha = 0.85f)
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .cosmicBackground()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                ExamPulseWaveLogo(size = 44.dp)
                Spacer(modifier = Modifier.width(8.dp))
                ExamPulseWordmark(
                    fontSize = 27.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF0B213C),
                    border = BorderStroke(1.2.dp, badgeBorderBrush)
                ) {
                    AutoSizeText(
                        text = "AI CLOUD",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        letterSpacing = 0.8.sp,
                        fontWeight = FontWeight.Bold,
                        color = PulseCyan,
                        minFontSize = 8.sp,
                        preferredMaxLines = 1,
                        allowWrapFallback = false,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Server-side test diagnostics & instant Google cloud sync across your devices.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                color = TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 10.dp)
            )

            Spacer(modifier = Modifier.height(26.dp))

            AnimatedVisibility(visible = !state.bannerMessage.isNullOrBlank()) {
                state.bannerMessage?.let { banner ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = WeakAmberContainer,
                        border = BorderStroke(1.dp, WeakAmber.copy(alpha = 0.75f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                            .testTag("auth_eviction_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.WarningAmber,
                                contentDescription = "Session Notice",
                                tint = WeakAmber,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = banner,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissBanner,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Dismiss Notice",
                                    tint = WeakAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = !state.errorMessage.isNullOrBlank()) {
                state.errorMessage?.let { err ->
                    ErrorBanner(
                        message = err,
                        onDismiss = onDismissBanner,
                        modifier = Modifier.padding(bottom = 14.dp)
                    )
                }
            }

            GlowingGradientCard(
                cornerRadius = 26.dp,
                borderColors = listOf(PulseCyan, NeonBlue, ElectricIndigo, VividPurple),
                fillColors = listOf(Color(0xFF12234C), Color(0xFF0B132B)),
                glowAlpha = 0.25f,
                borderWidth = 1.4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    AuthFeatureRow(
                        icon = AppIcons.CloudQueueOutlined,
                        tint = PulseCyan,
                        borderColors = listOf(PulseCyan, ElectricIndigo),
                        fillColors = listOf(Color(0xFF0E2C57), Color(0xFF141E4B)),
                        title = "Zero-Lag Server AI",
                        subtitle = "PDF extraction and study chat run on Google cloud servers — smooth even on <=4GB RAM phones."
                    )

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = Color(0xFF233568)
                    )

                    AuthFeatureRow(
                        icon = AppIcons.Sync,
                        tint = Color(0xFF9F8CFF),
                        borderColors = listOf(Color(0xFF547BFF), VividPurple),
                        fillColors = listOf(Color(0xFF17275E), Color(0xFF211C57)),
                        title = "Auto-Restore on New Phone",
                        subtitle = "Log in with Google on any phone to instantly load all reports, chapter reviews & chats."
                    )

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = Color(0xFF233568)
                    )

                    AuthFeatureRow(
                        icon = AppIcons.Devices,
                        tint = Color(0xFFFFB72B),
                        borderColors = listOf(PulseCyan.copy(alpha = 0.85f), ElectricIndigo),
                        fillColors = listOf(Color(0xFF0E2A52), Color(0xFF1A224F)),
                        title = "Multi-Device Sync & Control",
                        subtitle = "Stay signed in across your phones, view all active devices, and log out any device anytime from one phone."
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    // Primary Google CTA Capsule with Neon Gradient Glow
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .drawWithCache {
                                val radiusPx = 27.dp.toPx()
                                val cr = CornerRadius(radiusPx, radiusPx)
                                val glowStroke = Stroke(width = 4.5.dp.toPx())
                                val glowBrush = Brush.horizontalGradient(
                                    listOf(
                                        PulseCyan.copy(alpha = 0.28f),
                                        NeonBlue.copy(alpha = 0.25f),
                                        VividPurple.copy(alpha = 0.28f)
                                    )
                                )
                                onDrawBehind {
                                    drawRoundRect(brush = glowBrush, cornerRadius = cr, style = glowStroke)
                                }
                            }
                            .clip(RoundedCornerShape(27.dp))
                            .background(brush = ctaGradientBrush, shape = RoundedCornerShape(27.dp))
                            .border(
                                width = 1.1.dp,
                                brush = ctaBorderBrush,
                                shape = RoundedCornerShape(27.dp)
                            )
                            .clickable(
                                enabled = !state.isSigningIn,
                                role = Role.Button,
                                onClick = onGoogleSignIn
                            )
                            .testTag("google_sign_in_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        ) {
                            if (state.isSigningIn) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Signing in with Google…",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            } else {
                                GoogleGLogoBadge(size = 28.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Continue with Google",
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthFeatureRow(
    icon: ImageVector,
    tint: Color,
    borderColors: List<Color>,
    fillColors: List<Color>,
    title: String,
    subtitle: String
) {
    val iconBorder = remember(borderColors) { Brush.linearGradient(borderColors) }
    val iconFill = remember(fillColors) { Brush.verticalGradient(fillColors) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(iconFill)
                .border(1.2.dp, iconBorder, RoundedCornerShape(14.dp))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(23.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                color = TextSecondary
            )
        }
    }
}
