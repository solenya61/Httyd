package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.game.FlightUiState
import com.example.game.world.TimeOfDay
import com.example.ui.theme.AmberBeacon
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.NordicAbyss
import com.example.ui.theme.NordicMist
import com.example.ui.theme.NordicMistMuted
import com.example.ui.theme.NordicSlateElevated

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsOverlay(
  state: FlightUiState,
  onSelectTime: (TimeOfDay) -> Unit,
  onInvertYChange: (Boolean) -> Unit,
  onCameraShakeChange: (Boolean) -> Unit,
  onSoundEnabledChange: (Boolean) -> Unit,
  onReturnHome: () -> Unit,
  onResetJourney: () -> Unit,
  onClose: () -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color.Black.copy(alpha = 0.56f))
      .clickable { onClose() }
      .statusBarsPadding()
      .navigationBarsPadding()
      .padding(16.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier
        .widthIn(max = 460.dp)
        .fillMaxWidth()
        .clip(RoundedCornerShape(24.dp))
        .background(GlassSurface.copy(alpha = 0.94f))
        .border(1.dp, GlassBorder.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
        .clickable(enabled = false) {}
        .verticalScroll(rememberScrollState())
        .padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.action_settings),
          style = MaterialTheme.typography.headlineMedium,
          color = NordicMist,
        )
        IconButton(
          onClick = onClose,
          modifier = Modifier.testTag("close_settings_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.action_close),
            tint = NordicMist,
          )
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = stringResource(R.string.setting_atmosphere),
          style = MaterialTheme.typography.labelLarge,
          color = AmberBeacon,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          for (tod in TimeOfDay.entries) {
            val selected = tod == state.timeOfDay
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(if (selected) AmberBeacon.copy(alpha = 0.24f) else NordicSlateElevated)
                .border(1.dp, if (selected) AmberBeacon else GlassBorder.copy(alpha = 0.22f), RoundedCornerShape(22.dp))
                .clickable { onSelectTime(tod) }
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("time_chip_${tod.name.lowercase()}"),
            ) {
              Icon(
                imageVector = timeIcon(tod),
                contentDescription = null,
                tint = if (selected) AmberBeacon else NordicMistMuted,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = stringResource(tod.labelRes),
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) NordicMist else NordicMistMuted,
              )
            }
          }
        }
      }

      ToggleRow(
        title = stringResource(R.string.setting_invert_y),
        subtitle = stringResource(R.string.setting_invert_y_desc),
        checked = state.invertY,
        testTag = "invert_y_switch",
        onCheckedChange = onInvertYChange,
      )

      ToggleRow(
        title = stringResource(R.string.setting_camera_shake),
        subtitle = stringResource(R.string.setting_camera_shake_desc),
        checked = state.cameraShake,
        testTag = "camera_shake_switch",
        onCheckedChange = onCameraShakeChange,
      )

      ToggleRow(
        title = stringResource(R.string.setting_sound),
        subtitle = stringResource(R.string.setting_sound_desc),
        checked = state.soundEnabled,
        testTag = "sound_enabled_switch",
        onCheckedChange = onSoundEnabledChange,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = onReturnHome,
          modifier = Modifier.weight(1f).testTag("return_home_button"),
          shape = RoundedCornerShape(16.dp),
        ) {
          Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.action_return_home), style = MaterialTheme.typography.labelMedium)
        }
        Button(
          onClick = onResetJourney,
          colors = ButtonDefaults.buttonColors(containerColor = NordicSlateElevated, contentColor = NordicMist),
          modifier = Modifier.weight(1f).testTag("reset_journey_button"),
          shape = RoundedCornerShape(16.dp),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.setting_reset_journey), style = MaterialTheme.typography.labelMedium)
        }
      }
    }
  }
}

@Composable
private fun ToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  testTag: String,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(16.dp))
      .background(NordicSlateElevated.copy(alpha = 0.6f))
      .clickable { onCheckedChange(!checked) }
      .padding(horizontal = 14.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium, color = NordicMist)
      Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = NordicMistMuted)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = NordicAbyss,
        checkedTrackColor = AmberBeacon,
      ),
      modifier = Modifier.testTag(testTag),
    )
  }
}
