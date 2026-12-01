package com.cacaoscan.presentation.scan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Tipo de aviso emitido por un agente. */
enum class AgentNoticeKind {
    /** AgenteCalidadCaptura rechazo la foto. */
    PHOTO_REJECTED,

    /** AgenteDecision pide una segunda foto. */
    SECOND_PHOTO,

    /** AgenteDecision detecto un posible foco en el lote. */
    FOCUS_ALERT,
}

/**
 * Aviso de un agente: titulo corto + mensaje accionable.
 */
@Composable
fun AgentNotice(
    kind: AgentNoticeKind,
    message: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val (title, icon, container, content) = when (kind) {
        AgentNoticeKind.PHOTO_REJECTED -> NoticeStyle(
            "Repite la foto",
            Icons.Default.ErrorOutline,
            colors.errorContainer,
            colors.onErrorContainer,
        )

        AgentNoticeKind.SECOND_PHOTO -> NoticeStyle(
            "Falta una foto mas (2 de 2)",
            Icons.Default.CameraAlt,
            colors.secondaryContainer,
            colors.onSecondaryContainer,
        )

        AgentNoticeKind.FOCUS_ALERT -> NoticeStyle(
            "Posible foco en el lote",
            Icons.Default.Info,
            colors.tertiaryContainer,
            colors.onTertiaryContainer,
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(container, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics { contentDescription = "$title. $message" },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column {
            Text(text = title, style = MaterialTheme.typography.labelLarge, color = content)
            Text(text = message, style = MaterialTheme.typography.bodyMedium, color = content)
        }
    }
}

private data class NoticeStyle(
    val title: String,
    val icon: ImageVector,
    val container: Color,
    val content: Color,
)
