package app.vela.core.i18n

import app.vela.core.model.LaneSide
import java.util.Locale
import kotlin.math.roundToInt

/** Vietnamese navigation prompts. Road and destination labels remain source data (already in the
 *  local language), so only the words around them are translated. */
object ViNavStrings : NavStrings {
    override val locale: Locale = Locale("vi", "VN")

    override fun ferry() = "Đi phà"
    override fun toTrackStart() = "Đi đến điểm bắt đầu của lộ trình"
    override fun backToTrack() = "Quay lại lộ trình"
    override fun trackStarted() = "Đã bắt đầu lộ trình."
    override fun trackLeft() = "Đã rời lộ trình."
    override fun trackFollowing() = "Đang đi theo lộ trình."

    private fun turnWord(mod: String?): String = when ((mod ?: "").trim().lowercase()) {
        "left" -> "Rẽ trái"
        "right" -> "Rẽ phải"
        "slight left" -> "Chếch sang trái"
        "slight right" -> "Chếch sang phải"
        "sharp left" -> "Rẽ gắt sang trái"
        "sharp right" -> "Rẽ gắt sang phải"
        "uturn" -> "Quay đầu xe"
        else -> ""
    }

    private fun sideWord(mod: String?): String = when {
        mod?.contains("left") == true -> "trái"
        mod?.contains("right") == true -> "phải"
        else -> ""
    }

    override fun phrase(type: String, mod: String?, road: String?, dest: String?, exitNo: String?, rbExit: Int?): String {
        val onto = if (road != null) " vào $road" else ""
        val toward = when {
            dest != null -> " hướng $dest"
            road != null -> " vào $road"
            else -> ""
        }
        val t = turnWord(mod)
        val side = sideWord(mod)
        return when (type) {
            "depart" -> if (road != null) "Xuất phát trên $road" else "Bắt đầu lộ trình"
            "arrive" -> "Đến điểm đến"
            "turn", "end of road" -> if (t.isNotBlank()) "$t$onto" else "Đi thẳng$onto"
            "continue", "new name" -> when {
                side.isNotBlank() -> "Chếch sang $side$onto"
                road != null -> "Đi tiếp trên $road"
                else -> "Đi tiếp"
            }
            "merge" -> "Nhập làn$toward"
            "on ramp", "ramp" -> if (side.isNotBlank()) "Đi vào đường dẫn bên $side$toward" else "Đi vào đường dẫn$toward"
            "off ramp" -> if (exitNo != null) "Đi theo lối ra $exitNo$toward" else "Đi theo lối ra$toward"
            "fork" -> if (side.isNotBlank()) "Đi về bên $side ở ngã ba$toward" else "Đi thẳng ở ngã ba$toward"
            "roundabout", "rotary", "exit roundabout", "exit rotary" -> when {
                rbExit == null -> "Vào vòng xuyến$onto"
                mod == "straight" -> "Tại vòng xuyến, đi thẳng qua lối ra thứ $rbExit$onto"
                else -> "Tại vòng xuyến, đi theo lối ra thứ $rbExit$onto"
            }
            "roundabout turn" -> if (t.isNotBlank()) "Tại vòng xuyến, ${t.replaceFirstChar { it.lowercaseChar() }}$onto" else "Tại vòng xuyến, đi thẳng$onto"
            "uturn" -> "Quay đầu xe$onto"
            else -> if (t.isNotBlank()) "$t$onto" else "Đi tiếp$onto"
        }
    }

    private fun dec(v: Double): String = v.toString().replace('.', ',')

    override fun spokenDistance(meters: Double, imperial: Boolean): String = if (imperial) {
        val feet = meters * 3.28084
        if (feet < 800) "${(if (feet < 100) maxOf(10, (feet / 10).roundToInt() * 10) else (feet / 50).roundToInt() * 50)} feet"
        else {
            val miles = (meters / 1609.34 * 10).roundToInt() / 10.0
            if (miles == 1.0) "1 dặm" else "${dec(miles)} dặm"
        }
    } else {
        if (meters < 950) "${(meters / 10).roundToInt() * 10} mét"
        else {
            val km = (meters / 100).roundToInt() / 10.0
            if (km == 1.0) "1 ki-lô-mét" else "${dec(km)} ki-lô-mét"
        }
    }

    override fun inThen(distancePhrase: String, instruction: String): String = "Sau $distancePhrase, ${instruction.replaceFirstChar { it.lowercaseChar() }}"

    override fun arrived(): String = "Bạn đã đến nơi"

    override fun destinationSide(left: Boolean): String = if (left) "Điểm đến của bạn ở bên trái" else "Điểm đến của bạn ở bên phải"
    override fun destinationWillBe(left: Boolean?): String =
        left?.let { if (it) "Điểm đến của bạn sẽ ở bên trái" else "Điểm đến của bạn sẽ ở bên phải" } ?: destinationAhead()
    override fun destinationAhead(): String = "Điểm đến của bạn sẽ ở phía trước"

    override fun startNav(firstInstruction: String): String = "Bắt đầu dẫn đường. $firstInstruction"

    override fun reachedStop(label: String): String =
        if (label.isNotBlank()) "Bạn đã đến $label" else "Bạn đã đến điểm dừng"

    override fun stopAhead(label: String, left: Boolean?): String {
        val who = label.ifBlank { "điểm dừng của bạn" }
        return when (left) { true -> "$who sẽ ở bên trái"; false -> "$who sẽ ở bên phải"; null -> "$who sẽ ở phía trước" }
    }

    override fun thenStop(instruction: String, label: String, left: Boolean?): String =
        "$instruction, sau đó " + stopAhead(label, left)

    override fun intoLot(turnLeft: Boolean): String = if (turnLeft) "Rẽ trái vào bãi đỗ xe" else "Rẽ phải vào bãi đỗ xe"

    override fun intoLotThen(turnLeft: Boolean, label: String, left: Boolean?): String {
        val who = label.ifBlank { "điểm dừng của bạn" }
        val where = when (left) { true -> "ở bên trái"; false -> "ở bên phải"; null -> "ở phía trước" }
        return intoLot(turnLeft) + ", sau đó $who $where"
    }

    override fun thenNext(instruction: String, next: String): String =
        "$instruction, sau đó ${next.replaceFirstChar { it.lowercaseChar() }}"

    override fun fasterRoute(firstInstruction: String): String = "Chuyển sang lộ trình nhanh hơn. $firstInstruction"
    override fun rerouting(): String = "Đang tìm lại lộ trình"
    override fun fasterRouteAvailable(minutes: Int): String = "Có lộ trình nhanh hơn, tiết kiệm khoảng $minutes phút"
    override fun stopsNotIncluded(): String = "Không đưa được các điểm dừng của bạn vào lộ trình này. Vela sẽ tiếp tục thử."
    override fun leftYourRoute(): String = "Bạn đã rời lộ trình đã lưu. Đang đi theo đường nhanh nhất."

    override fun voiceTest(): String = "Giọng dẫn đường đã bật. Sau 400 mét, rẽ phải."

    override fun useLanes(side: LaneSide, count: Int): String {
        val where = when (side) { LaneSide.LEFT -> "bên trái"; LaneSide.RIGHT -> "bên phải"; LaneSide.CENTER -> "ở giữa" }
        return if (count > 1) "Đi $count làn $where" else "Đi làn $where"
    }

    override fun useLanesToDo(side: LaneSide, count: Int, instruction: String): String =
        useLanes(side, count) + ", rồi " + instruction.replaceFirstChar { it.lowercaseChar() }

    // The sign destinations after a colon are dropped from speech; the colon only follows " hướng ".
    override fun spokenSign(instruction: String): String {
        val t = instruction.indexOf(" hướng ")
        if (t < 0) return instruction
        val colon = instruction.indexOf(':', startIndex = t)
        return if (colon > 0) instruction.substring(0, colon) else instruction
    }

    override fun repeatShort(instruction: String): String = instruction.substringBefore(" hướng ")
}
