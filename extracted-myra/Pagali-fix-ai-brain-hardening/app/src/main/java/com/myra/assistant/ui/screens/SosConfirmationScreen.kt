package com.myra.assistant.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Final review gate for SOS. Confirm only opens a prefilled SMS draft;
 * the user must still review it and press Send in their SMS application.
 */
@Composable
fun SosConfirmationScreen(
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("SOS Alert", style = MaterialTheme.typography.headlineMedium)
        Text(
            "आप एक आपातकालीन संदेश तैयार करने जा रहे हैं। आगे बढ़ने से पहले नीचे दी गई जानकारी पढ़ लें।",
            style = MaterialTheme.typography.bodyLarge,
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("क्या होगा?", style = MaterialTheme.typography.titleMedium)
                Text("• MYRA आपके पहले सेव किए गए Prime Contact के लिए SMS draft खोलेगी।")
                Text("• उपलब्ध होने पर हाल की और पर्याप्त सटीक लोकेशन draft में जोड़ी जाएगी।")
                Text("• लोकेशन उपलब्ध न होने पर draft में यह साफ़ लिखा होगा।")
                Text("• SMS अपने-आप नहीं भेजा जाएगा।")
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                "SMS ऐप खुलने के बाद प्राप्तकर्ता और संदेश जाँचें। संदेश भेजने के लिए आपको स्वयं Send दबाना होगा।",
                modifier = Modifier.padding(18.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f),
            ) {
                Text("Cancel")
            }
            Button(
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
            ) {
                Text("Confirm & Open SMS")
            }
        }
    }
}
