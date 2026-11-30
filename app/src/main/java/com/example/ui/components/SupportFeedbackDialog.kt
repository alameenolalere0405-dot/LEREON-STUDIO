package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import com.example.ui.theme.LereonIcons
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.remote.FeedbackDoc
import com.example.util.ExternalLinks

@Composable
fun SupportFeedbackDialog(
    myTickets: List<FeedbackDoc>,
    isSubmitting: Boolean,
    statusMessage: String?,
    onSubmitTicket: (category: String, message: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var category by remember { mutableStateOf("AUTH") }
    var message by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f)
                .widthIn(max = 520.dp),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF141420),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(LereonIcons.SupportAgent, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Support & Feedback", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close Support", tint = Color.LightGray)
                    }
                }

                Text(
                    text = "Submit bug reports, login questions, or feature ideas straight to the LEREON Technologies support team.",
                    fontSize = 11.sp,
                    color = Color.Gray
                )
                TextButton(
                    onClick = { ExternalLinks.openLereonWebsite(context) },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("support_website_link")
                ) {
                    Icon(LereonIcons.Public, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Visit ${ExternalLinks.LEREON_WEBSITE_LABEL}", fontSize = 11.sp)
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("AUTH", "BUG", "FEATURE", "OTHER").forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat, fontSize = 10.sp) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text("Describe your issue or request") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("support_message_input")
                )

                if (!statusMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(statusMessage, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                }

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = {
                        if (message.isNotBlank()) {
                            onSubmitTicket(category, message)
                            message = ""
                        }
                    },
                    enabled = !isSubmitting && message.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().testTag("submit_support_ticket_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isSubmitting) "Sending..." else "Send Support Ticket")
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text("Your Submitted Tickets (${myTickets.size})", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(6.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(myTickets, key = { it.id }) { ticket ->
                        Surface(
                            color = Color(0xFF1A1A28),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFF2B2B40)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(ticket.category, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    Text(ticket.status, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD54F))
                                }
                                Text(ticket.message, fontSize = 12.sp, color = Color.White)
                                if (ticket.adminReply.isNotBlank()) {
                                    Surface(
                                        color = Color(0xFF13221C),
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Admin Reply: ${ticket.adminReply}",
                                            fontSize = 11.sp,
                                            color = Color(0xFF69F0AE),
                                            modifier = Modifier.padding(8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
