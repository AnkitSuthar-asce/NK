package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.components.NkLogoBadge
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalBillColors

@Composable
fun HomeScreen(
    savedBillCount: Int,
    userDisplayName: String? = null,
    userEmail: String? = null,
    userPhotoUrl: String? = null,
    onSignOut: () -> Unit = {},
    onCreateNewBill: () -> Unit,
    onOpenBills: () -> Unit,
    onTakePhotoImport: () -> Unit,
    onUploadPhotosImport: () -> Unit,
    onImportPdf: () -> Unit,
    onImportExcel: () -> Unit
) {
    var showAccountMenu by remember { mutableStateOf(false) }
    val billColors = LocalBillColors.current
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val bg = MaterialTheme.colorScheme.background

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        bg,
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        bg
                    )
                )
            )
    ) {
        // Subtle architectural drafting wood-grain line pattern
        Canvas(modifier = Modifier.fillMaxSize()) {
            val lineColor = secondary.copy(alpha = 0.055f)
            val step = 64f
            var y = 0f
            while (y < size.height) {
                drawLine(lineColor, Offset(0f, y), Offset(size.width, y - 32f), strokeWidth = 1.2f)
                y += step
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            val isWide = maxWidth >= 660.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isWide) 40.dp else 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    Spacer(Modifier.height(if (isWide) 24.dp else 8.dp))

                    // Brand Identity Header + Account Menu
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            NkLogoBadge(size = 54.dp, cornerRadius = 14.dp)
                            Column {
                                Text(
                                    text = stringResource(R.string.brand_title),
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.brand_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (!userEmail.isNullOrBlank() || !userDisplayName.isNullOrBlank()) {
                            Box {
                                val initial = (userDisplayName?.firstOrNull() ?: userEmail?.firstOrNull() ?: 'U').uppercaseChar()
                                IconButton(
                                    onClick = { showAccountMenu = true },
                                    modifier = Modifier.testTag("home_account_menu_btn")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                            .border(1.5.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!userPhotoUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = userPhotoUrl,
                                                contentDescription = stringResource(R.string.cd_account_menu),
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(
                                                text = initial.toString(),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        }
                                    }
                                }

                                DropdownMenu(
                                    expanded = showAccountMenu,
                                    onDismissRequest = { showAccountMenu = false }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = userDisplayName?.takeIf { it.isNotBlank() }
                                                ?: stringResource(R.string.account_signed_in_as),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (!userEmail.isNullOrBlank()) {
                                            Text(
                                                text = userEmail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = billColors.gridLine)
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_sign_out)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Outlined.Logout,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            showAccountMenu = false
                                            onSignOut()
                                        },
                                        modifier = Modifier.testTag("home_sign_out_btn")
                                    )
                                }
                            }
                        }
                    }

                    // Short clear guide for new users
                    Text(
                        text = "Make woodwork bills in seconds. All sizes are in inches (e.g. 96 x 12).",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.widthIn(max = 520.dp)
                    )

                    // Two primary Home actions: "Create new bill" & "Open bills"
                    if (isWide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            HeroActionCard(
                                title = stringResource(R.string.home_create_new_bill),
                                subtitle = stringResource(R.string.home_create_new_bill_desc),
                                icon = Icons.Outlined.Add,
                                isPrimary = true,
                                badgeText = null,
                                onClick = onCreateNewBill,
                                modifier = Modifier.weight(1f).testTag("home_create_new_bill_btn")
                            )
                            HeroActionCard(
                                title = stringResource(R.string.home_open_bills),
                                subtitle = stringResource(R.string.home_open_bills_desc),
                                icon = Icons.Outlined.FolderOpen,
                                isPrimary = false,
                                badgeText = if (savedBillCount > 0) "$savedBillCount saved" else "Empty",
                                onClick = onOpenBills,
                                modifier = Modifier.weight(1f).testTag("home_open_bills_btn")
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            HeroActionCard(
                                title = stringResource(R.string.home_create_new_bill),
                                subtitle = stringResource(R.string.home_create_new_bill_desc),
                                icon = Icons.Outlined.Add,
                                isPrimary = true,
                                badgeText = null,
                                onClick = onCreateNewBill,
                                modifier = Modifier.fillMaxWidth().testTag("home_create_new_bill_btn")
                            )
                            HeroActionCard(
                                title = stringResource(R.string.home_open_bills),
                                subtitle = stringResource(R.string.home_open_bills_desc),
                                icon = Icons.Outlined.FolderOpen,
                                isPrimary = false,
                                badgeText = if (savedBillCount > 0) "$savedBillCount saved" else "0 saved",
                                onClick = onOpenBills,
                                modifier = Modifier.fillMaxWidth().testTag("home_open_bills_btn")
                            )
                        }
                    }

                    // Quick Import Strip
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.home_import_quick),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isWide) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                QuickImportTile("Camera", Icons.Outlined.CameraAlt, onTakePhotoImport, Modifier.weight(1f).testTag("home_import_camera_btn"))
                                QuickImportTile("Photos", Icons.Outlined.PhotoLibrary, onUploadPhotosImport, Modifier.weight(1f).testTag("home_import_photos_btn"))
                                QuickImportTile("PDF", Icons.Outlined.Description, onImportPdf, Modifier.weight(1f).testTag("home_import_pdf_btn"))
                                QuickImportTile("Excel", Icons.Outlined.TableChart, onImportExcel, Modifier.weight(1f).testTag("home_import_excel_btn"))
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    QuickImportTile("Take Photo", Icons.Outlined.CameraAlt, onTakePhotoImport, Modifier.weight(1f).testTag("home_import_camera_btn"))
                                    QuickImportTile("Upload Photos", Icons.Outlined.PhotoLibrary, onUploadPhotosImport, Modifier.weight(1f).testTag("home_import_photos_btn"))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    QuickImportTile("Import PDF", Icons.Outlined.Description, onImportPdf, Modifier.weight(1f).testTag("home_import_pdf_btn"))
                                    QuickImportTile("Import Excel", Icons.Outlined.TableChart, onImportExcel, Modifier.weight(1f).testTag("home_import_excel_btn"))
                                }
                            }
                        }
                    }

                    // Subtle trust footer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(primary.copy(alpha = 0.05f))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(secondary)
                        )
                        Text(
                            text = "Auto-saved on this device • Free AI Vision with offline backup.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun HeroActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isPrimary: Boolean,
    badgeText: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isPrimary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
    val contentColor = if (isPrimary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subColor = if (isPrimary) contentColor.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant
    val accentBg = if (isPrimary) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.secondaryContainer
    val accentFg = if (isPrimary) Color.White else MaterialTheme.colorScheme.onSecondaryContainer

    Card(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .border(
                width = if (isPrimary) 0.dp else 1.dp,
                color = if (isPrimary) Color.Transparent else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(22.dp)
            ),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isPrimary) 6.dp else 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accentBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentFg,
                        modifier = Modifier.size(26.dp)
                    )
                }

                if (badgeText != null) {
                    StatusPill(
                        label = badgeText,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = contentColor.copy(alpha = 0.85f)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = contentColor
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = subColor
                )
            }
        }
    }
}

@Composable
private fun QuickImportTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
