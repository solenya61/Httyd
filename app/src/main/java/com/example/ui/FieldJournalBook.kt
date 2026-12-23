package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.FlightUiState
import com.example.game.JournalTab
import com.example.game.engine.Math3D
import com.example.game.world.DragonSpecies
import com.example.game.world.FieldCatalog
import com.example.game.world.Landmark
import com.example.game.world.SkarvikLandmarks
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

// Aged parchment field notebook palette
private val ParchmentLight = Color(0xFFF3E9D2)
private val ParchmentMid = Color(0xFFE9DAC0)
private val ParchmentEdge = Color(0xFFCDB996)
private val LeatherDark = Color(0xFF3E291C)
private val LeatherTrim = Color(0xFF6B4830)
private val SepiaInk = Color(0xFF2F2116)
private val SepiaMuted = Color(0xFF654D38)
private val WaxCrimson = Color(0xFF9C3325)
private val SeaInk = Color(0xFF1E6A73)
private val GoldInk = Color(0xFFB57224)

@Composable
fun FieldJournalBookOverlay(
  state: FlightUiState,
  onSelectTab: (JournalTab) -> Unit,
  onFlyToLandmark: (Landmark) -> Unit,
  onClose: () -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color.Black.copy(alpha = 0.62f))
      .clickable { onClose() }
      .statusBarsPadding()
      .navigationBarsPadding()
      .padding(horizontal = 14.dp, vertical = 18.dp),
    contentAlignment = Alignment.Center,
  ) {
    // Outer worn leather book cover framing the aged parchment page
    Column(
      modifier = Modifier
        .widthIn(max = 520.dp)
        .fillMaxWidth()
        .heightIn(max = 680.dp)
        .clip(RoundedCornerShape(22.dp))
        .background(LeatherDark)
        .border(2.dp, LeatherTrim, RoundedCornerShape(22.dp))
        .clickable(enabled = false) {}
        .padding(8.dp),
    ) {
      // Inner aged parchment leaf
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f, fill = false)
          .clip(RoundedCornerShape(16.dp))
          .background(
            Brush.radialGradient(
              colors = listOf(ParchmentLight, ParchmentMid, ParchmentEdge),
            ),
          )
          .border(1.dp, SepiaMuted.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
          .padding(horizontal = 16.dp, vertical = 12.dp),
      ) {
        // Header with title and close wax button
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column {
            Text(
              text = stringResource(R.string.action_journal),
              style = MaterialTheme.typography.headlineMedium,
              color = SepiaInk,
            )
            Text(
              text = "${state.discoveredCount}/${state.totalLandmarks} bölge  ·  ${state.spottedSpeciesCount}/${state.totalSpecies} ejderha türü",
              style = MaterialTheme.typography.labelMedium,
              color = SepiaMuted,
            )
          }
          IconButton(
            onClick = onClose,
            modifier = Modifier.testTag("close_journal_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.action_close),
              tint = SepiaInk,
            )
          }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Bookmark Page Tabs (Harita / Ejderhalar / Bölgeler)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          BookTabButton(
            label = stringResource(R.string.journal_tab_map),
            selected = state.journalTab == JournalTab.MAP,
            testTag = "journal_tab_map",
            modifier = Modifier.weight(1f),
            onClick = { onSelectTab(JournalTab.MAP) },
          )
          BookTabButton(
            label = stringResource(R.string.journal_tab_dragons),
            selected = state.journalTab == JournalTab.DRAGONS,
            testTag = "journal_tab_dragons",
            modifier = Modifier.weight(1f),
            onClick = { onSelectTab(JournalTab.DRAGONS) },
          )
          BookTabButton(
            label = stringResource(R.string.journal_tab_regions),
            selected = state.journalTab == JournalTab.REGIONS,
            testTag = "journal_tab_regions",
            modifier = Modifier.weight(1f),
            onClick = { onSelectTab(JournalTab.REGIONS) },
          )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = SepiaMuted.copy(alpha = 0.30f))
        Spacer(modifier = Modifier.height(10.dp))

        // Active page content
        when (state.journalTab) {
          JournalTab.MAP -> DynamicMapPage(
            state = state,
            onFlyToLandmark = onFlyToLandmark,
          )
          JournalTab.DRAGONS -> DragonBestiaryPage(state = state)
          JournalTab.REGIONS -> RegionsAndBerriesPage(
            state = state,
            onFlyToLandmark = onFlyToLandmark,
          )
        }
      }
    }
  }
}

@Composable
private fun BookTabButton(
  label: String,
  selected: Boolean,
  testTag: String,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
      .height(48.dp)
      .clip(RoundedCornerShape(10.dp))
      .background(if (selected) WaxCrimson else ParchmentEdge.copy(alpha = 0.65f))
      .border(1.dp, if (selected) WaxCrimson else SepiaMuted.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
      .clickable { onClick() }
      .testTag(testTag),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
      ),
      color = if (selected) ParchmentLight else SepiaInk,
    )
  }
}

@Composable
private fun DynamicMapPage(
  state: FlightUiState,
  onFlyToLandmark: (Landmark) -> Unit,
) {
  // Expanded world bounds mapped onto the hand-drawn nautical parchment chart
  val minX = -420f; val maxX = 420f
  val minZ = -480f; val maxZ = 290f

  LazyColumn(
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Text(
        text = stringResource(R.string.map_hint),
        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
        color = SepiaMuted,
      )
    }

    item {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(1.05f)
          .clip(RoundedCornerShape(14.dp))
          .background(Color(0xFFD6C7A8))
          .border(1.4.dp, SepiaMuted.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
          .pointerInput(Unit) {
            detectTapGestures { tap ->
              val w = size.width.toFloat()
              val h = size.height.toFloat()
              for (lm in SkarvikLandmarks.ALL) {
                val px = ((lm.x - minX) / (maxX - minX)) * w
                val py = ((lm.z - minZ) / (maxZ - minZ)) * h
                if (hypot(tap.x - px, tap.y - py) < 58f) {
                  onFlyToLandmark(lm)
                  break
                }
              }
            }
          }
          .testTag("dynamic_map_canvas"),
      ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
          val w = size.width
          val h = size.height
          fun toMap(wx: Float, wz: Float): Offset = Offset(
            x = ((wx - minX) / (maxX - minX)) * w,
            y = ((wz - minZ) / (maxZ - minZ)) * h,
          )

          // Nautical latitude/longitude ink grid lines
          for (i in 1..4) {
            drawLine(SepiaMuted.copy(alpha = 0.14f), Offset(w * i / 5f, 0f), Offset(w * i / 5f, h), 1f)
            drawLine(SepiaMuted.copy(alpha = 0.14f), Offset(0f, h * i / 5f), Offset(w, h * i / 5f), 1f)
          }

          // Hand-drawn island landmass ink silhouettes (including new outer regions!)
          val islands = listOf(
            Triple(-36f, 40f, 40f),
            Triple(42f, 48f, 34f),
            Triple(-134f, -40f, 24f),
            Triple(-118f, -108f, 22f),
            Triple(18f, -182f, 54f),
            Triple(-74f, -240f, 52f),
            Triple(152f, -56f, 36f),
            Triple(-214f, 122f, 56f), // Kızıl Koy
            Triple(214f, 114f, 54f),  // Doğu İskelesi
            Triple(-260f, -385f, 76f), // Kuzeybuz Fiyordu
            Triple(48f, -430f, 92f),
            Triple(320f, -280f, 74f),
          )
          for ((ix, iz, rad) in islands) {
            val c = toMap(ix, iz)
            val rPx = (rad / (maxX - minX)) * w
            drawCircle(color = SeaInk.copy(alpha = 0.12f), radius = rPx * 1.38f, center = c)
            drawCircle(color = Color(0xFFB7A683), radius = rPx, center = c)
            drawCircle(color = SepiaInk.copy(alpha = 0.45f), radius = rPx, center = c, style = Stroke(width = 1.6f))
          }

          // Houses & NPC villager lantern markers on the parchment map
          for (house in com.example.game.world.WorldSettlements.HOUSES) {
            val hp = toMap(house.x, house.z)
            drawRect(
              color = LeatherDark,
              topLeft = Offset(hp.x - 4f, hp.y - 4f),
              size = androidx.compose.ui.geometry.Size(8f, 8f),
            )
          }
          for (npc in com.example.game.world.WorldSettlements.NPCS) {
            val np = toMap(npc.x, npc.z)
            drawCircle(color = Color(0xFFF6C25B), radius = 3.8f, center = np)
            drawCircle(color = SepiaInk, radius = 3.8f, center = np, style = Stroke(1f))
          }

          // Sea-cave tunnel dashed route through Fısıltı Mağarası
          val cS = toMap(18f, -128f)
          val cN = toMap(18f, -236f)
          drawLine(
            color = SeaInk.copy(alpha = 0.85f),
            start = cS,
            end = cN,
            strokeWidth = 4f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f)),
          )

          // Dynamic Fog-of-War cloud patches over undiscovered landmarks
          for (lm in SkarvikLandmarks.ALL) {
            if (lm.id !in state.discoveredIds) {
              val c = toMap(lm.x, lm.z)
              drawCircle(
                brush = Brush.radialGradient(
                  colors = listOf(
                    Color(0xFFCBBBA0).copy(alpha = 0.78f),
                    Color(0xFFCBBBA0).copy(alpha = 0.32f),
                    Color.Transparent,
                  ),
                  center = c,
                  radius = w * 0.22f,
                ),
                radius = w * 0.22f,
                center = c,
              )
            }
          }

          // Sky-berry buff locations (revealed when collected!)
          for (b in FieldCatalog.BERRIES) {
            val p = toMap(b.x, b.z)
            val known = b.id in state.discoveredBerryIds
            drawCircle(
              color = if (known) Color(b.colorR, b.colorG, b.colorB, 0.92f) else SepiaMuted.copy(alpha = 0.25f),
              radius = if (known) 6f else 3.5f,
              center = p,
            )
            if (known) {
              drawCircle(SepiaInk.copy(alpha = 0.65f), radius = 6f, center = p, style = Stroke(1.4f))
            }
          }

          // Dragon population habitat rings (color-coded by species once spotted!)
          for (sp in FieldCatalog.SPECIES) {
            val c = toMap(sp.homeX, sp.homeZ)
            val spotted = sp.id in state.spottedSpeciesIds
            val col = if (spotted) Color(sp.emissiveR, sp.emissiveG, sp.emissiveB, 0.78f) else SepiaMuted.copy(alpha = 0.30f)
            val ringRadius = if (sp.isWaterTitan) 20f else 14f
            drawCircle(
              color = col,
              radius = ringRadius,
              center = c,
              style = Stroke(width = if (sp.isWaterTitan) 2.0f else 1.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f))),
            )
            if (spotted) {
              drawCircle(color = col.copy(alpha = 0.9f), radius = if (sp.isWaterTitan) 4.2f else 3.0f, center = c)
            }
          }

          // Landmark pins (diamond wax seal marks)
          for (lm in SkarvikLandmarks.ALL) {
            val c = toMap(lm.x, lm.z)
            val discovered = lm.id in state.discoveredIds
            val pinColor = when {
              lm.isCave -> SeaInk
              discovered -> GoldInk
              else -> WaxCrimson
            }
            val r = if (discovered) 8.5f else 7.5f
            val path = Path().apply {
              moveTo(c.x, c.y - r)
              lineTo(c.x + r, c.y)
              lineTo(c.x, c.y + r)
              lineTo(c.x - r, c.y)
              close()
            }
            drawPath(path, pinColor)
            drawPath(path, SepiaInk, style = Stroke(width = 1.4f))
          }

          // Player live dragon position & heading arrow
          val pPos = toMap(state.dragonX, state.dragonZ)
          val rad = (state.headingDeg - 90f) * Math3D.DEG_TO_RAD
          val fx = cos(rad); val fy = sin(rad)
          val rx = -fy; val ry = fx
          val arrow = Path().apply {
            moveTo(pPos.x + fx * 12f, pPos.y + fy * 12f)
            lineTo(pPos.x - fx * 8f + rx * 7f, pPos.y - fy * 8f + ry * 7f)
            lineTo(pPos.x - fx * 4f, pPos.y - fy * 4f)
            lineTo(pPos.x - fx * 8f - rx * 7f, pPos.y - fy * 8f - ry * 7f)
            close()
          }
          drawPath(arrow, SepiaInk)
          drawPath(arrow, ParchmentLight, style = Stroke(1.3f))
        }
      }
    }

    // Map legend row
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
      ) {
        LegendDot(GoldInk, stringResource(R.string.map_legend_landmark))
        LegendDot(Color(0xFF42D6C8), stringResource(R.string.map_legend_berry))
        LegendDot(WaxCrimson, stringResource(R.string.map_legend_dragon))
      }
    }

    // Compact quick-glide landmark list beneath the map
    items(SkarvikLandmarks.ALL, key = { "map_${it.id}" }) { lm ->
      val dx = lm.x - state.dragonX; val dz = lm.z - state.dragonZ
      val dist = sqrt(dx * dx + dz * dz).toInt()
      val discovered = lm.id in state.discoveredIds
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .background(ParchmentLight.copy(alpha = 0.72f))
          .border(0.8.dp, SepiaMuted.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
          .clickable { onFlyToLandmark(lm) }
          .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = lm.title,
            style = MaterialTheme.typography.titleMedium,
            color = SepiaInk,
          )
          Text(
            text = "${if (discovered) "Keşfedildi" else "Sisli Bölge"}  ·  $dist m",
            style = MaterialTheme.typography.labelSmall,
            color = if (lm.isCave) SeaInk else SepiaMuted,
          )
        }
        Icon(
          imageVector = Icons.Rounded.Navigation,
          contentDescription = stringResource(R.string.action_fly_toward),
          tint = WaxCrimson,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

@Composable
private fun LegendDot(color: Color, label: String) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Box(
      modifier = Modifier
        .size(9.dp)
        .clip(CircleShape)
        .background(color)
        .border(0.8.dp, SepiaInk.copy(alpha = 0.5f), CircleShape),
    )
    Spacer(modifier = Modifier.width(5.dp))
    Text(label, style = MaterialTheme.typography.labelSmall, color = SepiaMuted)
  }
}

@Composable
private fun DragonBestiaryPage(state: FlightUiState) {
  LazyColumn(
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item(key = "player_${FieldCatalog.PLAYER_DRAGON.id}") {
      DragonSketchCard(species = FieldCatalog.PLAYER_DRAGON, spotted = true, isMount = true)
    }
    items(FieldCatalog.SPECIES, key = { it.id }) { sp ->
      val spotted = sp.id in state.spottedSpeciesIds
      DragonSketchCard(species = sp, spotted = spotted, isMount = false)
    }
  }
}

@Composable
private fun DragonSketchCard(species: DragonSpecies, spotted: Boolean, isMount: Boolean) {
  val classColor = Color(species.dragonClass.colorHex)
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(ParchmentLight.copy(alpha = 0.82f))
      .border(1.dp, if (spotted) classColor.copy(alpha = 0.65f) else SepiaMuted.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
      .padding(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
        Text(
          text = species.name,
          style = MaterialTheme.typography.titleLarge,
          color = SepiaInk,
        )
        Text(
          text = "${species.englishName}  ·  ${species.dragonClass.turkishName}",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
          color = classColor,
        )
        Text(
          text = "${stringResource(R.string.species_habitat_label)}: ${species.regionName}",
          style = MaterialTheme.typography.labelSmall,
          color = SepiaMuted,
        )
      }
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(12.dp))
          .background(
            when {
              isMount -> SeaInk.copy(alpha = 0.16f)
              spotted -> WaxCrimson.copy(alpha = 0.14f)
              else -> SepiaMuted.copy(alpha = 0.12f)
            }
          )
          .padding(horizontal = 8.dp, vertical = 4.dp),
      ) {
        Text(
          text = when {
            isMount -> "Bineğin"
            spotted -> stringResource(R.string.species_spotted)
            else -> stringResource(R.string.species_unseen)
          },
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = when {
            isMount -> SeaInk
            spotted -> WaxCrimson
            else -> SepiaMuted
          },
        )
      }
    }

    Spacer(modifier = Modifier.height(8.dp))

    // Canon fandom dimensions bar
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(8.dp))
        .background(ParchmentMid.copy(alpha = 0.7f))
        .padding(horizontal = 10.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = "Boy: ${species.canonLength}",
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = SepiaInk,
      )
      Text(
        text = "Kanat: ${species.canonWingspan}",
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = SepiaInk,
      )
    }

    if (species.sketchRes != null) {
      Spacer(modifier = Modifier.height(8.dp))
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(4f / 3f)
          .clip(RoundedCornerShape(10.dp))
          .border(0.8.dp, SepiaMuted.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
      ) {
        Image(
          painter = painterResource(id = species.sketchRes),
          contentDescription = species.name,
          contentScale = ContentScale.Crop,
          modifier = Modifier
            .fillMaxSize()
            .alpha(if (spotted) 1f else 0.42f),
        )
      }
    } else {
      Spacer(modifier = Modifier.height(6.dp))
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(8.dp))
          .border(0.8.dp, classColor.copy(alpha = 0.30f), RoundedCornerShape(8.dp))
          .padding(horizontal = 10.dp, vertical = 7.dp),
      ) {
        Box(
          modifier = Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(Color(species.emissiveR, species.emissiveG, species.emissiveB)),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = if (spotted) species.traits else "${species.regionName} semalarında ara",
          style = MaterialTheme.typography.bodyMedium.copy(
            fontStyle = if (spotted) FontStyle.Normal else FontStyle.Italic,
          ),
          color = if (spotted) SepiaInk else SepiaMuted,
        )
      }
    }

    Spacer(modifier = Modifier.height(8.dp))
    if (species.sketchRes != null) {
      Text(
        text = species.traits,
        style = MaterialTheme.typography.bodyMedium,
        color = SepiaInk,
      )
      Spacer(modifier = Modifier.height(4.dp))
    }
    Text(
      text = "${stringResource(R.string.species_food_label)}: ${species.favoriteFood}",
      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
      color = SepiaInk,
    )
    Text(
      text = species.bondNote,
      style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
      color = SepiaMuted,
    )
  }
}

@Composable
private fun RegionsAndBerriesPage(
  state: FlightUiState,
  onFlyToLandmark: (Landmark) -> Unit,
) {
  LazyColumn(
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (state.discoveredCount == state.totalLandmarks) {
      item {
        Text(
          text = stringResource(R.string.all_discovered_note),
          style = MaterialTheme.typography.bodyMedium,
          color = SeaInk,
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SeaInk.copy(alpha = 0.12f))
            .padding(12.dp),
        )
      }
    }

    items(SkarvikLandmarks.ALL, key = { "reg_${it.id}" }) { lm ->
      val discovered = lm.id in state.discoveredIds
      val accent = if (lm.isCave) SeaInk else WaxCrimson
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(14.dp))
          .background(ParchmentLight.copy(alpha = 0.78f))
          .border(0.8.dp, if (discovered) accent.copy(alpha = 0.5f) else SepiaMuted.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
          .padding(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
              imageVector = if (discovered) Icons.Rounded.CheckCircle else Icons.Rounded.Explore,
              contentDescription = null,
              tint = if (discovered) accent else SepiaMuted,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column {
              Text(lm.chapterLabel, style = MaterialTheme.typography.labelSmall, color = accent)
              Text(lm.title, style = MaterialTheme.typography.titleMedium, color = SepiaInk)
            }
          }
          Button(
            onClick = { onFlyToLandmark(lm) },
            colors = ButtonDefaults.buttonColors(
              containerColor = accent.copy(alpha = 0.14f),
              contentColor = accent,
            ),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.testTag("fly_to_${lm.id}"),
          ) {
            Text(stringResource(R.string.action_fly_toward), style = MaterialTheme.typography.labelMedium)
          }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = if (discovered) lm.storyText else lm.subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = SepiaMuted,
        )
      }
    }
  }
}
