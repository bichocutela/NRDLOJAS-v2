package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R

private val mascotResources = listOf(
    R.drawable.nrd_avatar_01, R.drawable.nrd_avatar_02, R.drawable.nrd_avatar_03,
    R.drawable.nrd_avatar_04, R.drawable.nrd_avatar_05, R.drawable.nrd_avatar_06,
    R.drawable.nrd_avatar_07, R.drawable.nrd_avatar_08, R.drawable.nrd_avatar_09
)

@Composable
internal fun ProfileAvatarCircle(
    avatarId: Int,
    officialPhoto: Any?,
    size: Dp,
    onClick: (() -> Unit)? = null,
    description: String = "Escolher avatar"
) {
    val colors = MaterialTheme.colorScheme
    val mascot = mascotResources.getOrNull(avatarId - 1)
    Box(
        modifier = Modifier.size(size).clip(CircleShape)
            .background(colors.primaryContainer)
            .then(if (onClick != null) Modifier.clickable(
                role = Role.Button, onClickLabel = "Escolher avatar", onClick = onClick
            ) else Modifier)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        if (mascot != null) {
            Image(
                painter = painterResource(mascot),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            NossaGenteProfileAvatar(
                photoModel = officialPhoto, size = size, iconSize = size / 2,
                shape = CircleShape, backgroundColor = colors.primaryContainer,
                iconTint = colors.onPrimaryContainer
            )
        }
    }
}

@Composable
internal fun ProfileAvatarPicker(
    currentAvatar: Int,
    hasOfficialPhoto: Boolean,
    onViewOfficialPhoto: () -> Unit,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    var pending by remember(currentAvatar) { mutableIntStateOf(currentAvatar) }
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Escolher avatar") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Escolha um dos mascotes do NRD para personalizar o seu perfil.")
                for (row in 0 until 3) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (col in 1..3) {
                            val id = row * 3 + col
                            val selected = pending == id
                            Column(
                                modifier = Modifier.weight(1f)
                                    .selectable(selected = selected, role = Role.RadioButton, onClick = { pending = id })
                                    .padding(2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                                        .border(if (selected) 3.dp else 1.dp,
                                            if (selected) colors.primary else colors.outlineVariant, CircleShape)
                                        .padding(4.dp)
                                        .clip(CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(painterResource(mascotResources[id - 1]), null,
                                        Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                }
                                Text("Avatar $id", style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) colors.primary else colors.onSurfaceVariant)
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().selectable(
                        selected = pending == DEFAULT_AVATAR, role = Role.RadioButton,
                        onClick = { pending = DEFAULT_AVATAR }
                    ).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = pending == DEFAULT_AVATAR, onClick = null)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Default.Person, null, tint = colors.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    Text("Usar perfil padrão")
                }
                if (hasOfficialPhoto) {
                    TextButton(onClick = onViewOfficialPhoto) { Text("Ver foto oficial do perfil") }
                }
            }
        },
        confirmButton = { Button(onClick = { onSelect(pending) }) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
