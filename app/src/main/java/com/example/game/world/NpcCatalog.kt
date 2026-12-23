package com.example.game.world

data class VillageHouse(
  val id: String,
  val name: String,
  val x: Float,
  val z: Float,
  val width: Float,
  val depth: Float,
  val height: Float,
  val yawDeg: Float,
  val hasPorch: Boolean = true,
  val useGlbHouse: Boolean = false,
)

data class NpcCharacter(
  val id: String,
  val name: String,
  val role: String,
  val x: Float,
  val z: Float,
  val facingDeg: Float,
  val cloakR: Float,
  val cloakG: Float,
  val cloakB: Float,
  val lines: List<String>,
)

object WorldSettlements {
  val HOUSES: List<VillageHouse> = listOf(
    VillageHouse(
      id = "smith_longhouse",
      name = "Demirci'nin Evi",
      x = -34f,
      z = 34f,
      width = 11f,
      depth = 7.4f,
      height = 5.4f,
      yawDeg = 18f,
      useGlbHouse = true,
    ),
    VillageHouse(
      id = "hunter_cottage",
      name = "Kızıl Koy Kulübesi",
      x = -216f,
      z = 116f,
      width = 9.2f,
      depth = 6.8f,
      height = 4.8f,
      yawDeg = -32f,
    ),
    VillageHouse(
      id = "keeper_house",
      name = "Fener Bakıcısı'nın Evi",
      x = -84f,
      z = -232f,
      width = 8.8f,
      depth = 6.6f,
      height = 4.8f,
      yawDeg = 12f,
    ),
    VillageHouse(
      id = "east_dock_lodge",
      name = "Doğu İskelesi Evi",
      x = 212f,
      z = 112f,
      width = 9.6f,
      depth = 6.8f,
      height = 5.0f,
      yawDeg = -18f,
    ),
  )

  val NPCS: List<NpcCharacter> = listOf(
    NpcCharacter(
      id = "borik",
      name = "Borik",
      role = "Demirci",
      x = -26f,
      z = 42f,
      facingDeg = 20f,
      cloakR = 0.72f,
      cloakG = 0.28f,
      cloakB = 0.20f,
      lines = listOf(
        "Eyeri yeni yağladım. Kuzeydeki Fısıltı Mağarası'nın mavi taşlarına yakın uç, alevin orada daha parlak yanar.",
        "Eğer Kızıl Koy'a uğrarsan Avcı Sigrid'e selam söyle; yüksek kayalardaki Kor Kanadı'nı o herkesten iyi tanır.",
      ),
    ),
    NpcCharacter(
      id = "astrid",
      name = "Astrid",
      role = "Ejderha Binicisi",
      x = -14f,
      z = 44f,
      facingDeg = -25f,
      cloakR = 0.18f,
      cloakG = 0.44f,
      cloakB = 0.72f,
      lines = listOf(
        "Doğu tepelerinde Ölümcül Nadder'ı gördüm. Rüzgâra karşı dönüp diken yağmurundan kaçmayı sakın unutma!",
        "Bulut Sıçrayan ise kuzey fiyordunda Şaşkın Canavar'ın yakınlarında süzülüyor. Dört kanadıyla gökte harika görünüyor.",
      ),
    ),
    NpcCharacter(
      id = "sigrid",
      name = "Sigrid",
      role = "Avcı",
      x = -207f,
      z = 123f,
      facingDeg = 35f,
      cloakR = 0.22f,
      cloakG = 0.56f,
      cloakB = 0.54f,
      lines = listOf(
        "Rüzgâr Yemişi'ni havada kaparsan ejderhan kısa sürede fırtına gibi hızlanır. Sütunların arasına bak.",
        "İkiz Kemerler civarında Dalga Ejderi süzülüyor. Su yüzeyini sıyırırsan seninle yarışmaya gelir.",
      ),
    ),
    NpcCharacter(
      id = "torvald",
      name = "Torvald",
      role = "Fener Gözcüsü",
      x = -75f,
      z = -226f,
      facingDeg = -25f,
      cloakR = 0.80f,
      cloakG = 0.58f,
      cloakB = 0.24f,
      lines = listOf(
        "Bu fener yıllardır kimseyi çağırmıyordu. Şimdi yeniden kanat sesleri duyduğuma memnunum.",
        "Doğu İskelesi ve Kuzeybuz Fiyordu'na kadar uzanan geniş suları keşfet; defterindeki harita her rüzgârla büyüyecek.",
      ),
    ),
  )
}
