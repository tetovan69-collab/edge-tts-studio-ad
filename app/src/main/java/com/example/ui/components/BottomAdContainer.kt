package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R

/**
 * Fixed 50dp (50px standard banner height) Bottom Ad Container anchored at the bottom of the screen.
 *
 * ============================================================================
 * PLACE YOUR BANNER AD CODE HERE / ضع كود إعلان البانر (Banner Ad) هنا
 * ----------------------------------------------------------------------------
 * Replace the placeholder Box content below with your Ad SDK view, e.g. AdMob:
 *
 *   AndroidView(
 *       modifier = Modifier.fillMaxWidth().height(50.dp),
 *       factory = { context ->
 *           com.google.android.gms.ads.AdView(context).apply {
 *               setAdSize(com.google.android.gms.ads.AdSize.BANNER)
 *               adUnitId = "ca-app-pub-XXXXXXXXXXXXXXXX/YYYYYYYYYY"
 *               loadAd(com.google.android.gms.ads.AdRequest.Builder().build())
 *           }
 *       }
 *   )
 * ============================================================================
 */
@Composable
fun BottomAdContainer(
    modifier: Modifier = Modifier
) {
    val containerCd = stringResource(id = R.string.ad_banner_container_cd)

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .then(modifier)
            .semantics { contentDescription = containerCd }
            .testTag("bottom_ad_container")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                // =====================================================================
                // AD CODE SLOT (50dp height): Insert your Banner Ad SDK Composable here
                // مكان وضع كود الإعلان (ارتفاع ثابت 50dp): استبدل هذا العنصر بكود الإعلان
                // =====================================================================
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                    ),
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .fillMaxSize()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(id = R.string.ad_banner_placeholder_label),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
