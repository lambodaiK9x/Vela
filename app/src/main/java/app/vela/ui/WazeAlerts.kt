package app.vela.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.vela.data.WazeMod

/** Words for Waze Mod's alert codes (HLP/1 table 4.2), in Vietnamese as its drivers are. */
object WazeAlertText {
    private val LABELS = ("Cảnh sát giao thông|Camera bắn tốc độ|Camera đèn đỏ|Nguy hiểm|Tai nạn|Kẹt xe|Đường đóng|" +
        "Giới hạn tốc độ mới|Cấm vượt|Hết cấm vượt|Giao cắt đường sắt|Trạm thu phí|Xe dừng đỗ|Công trường|Ổ gà|" +
        "Thời tiết xấu|Làn bị chặn|Đoạn đường nguy hiểm|Lối ra cao tốc|Trạm dừng cao tốc|Trạm dừng nghỉ|" +
        "Hết hạn chế tốc độ|Vào khu dân cư|Hết khu dân cư|Hết mọi lệnh cấm|Cấm ô tô|Cấm xe máy|Cấm rẽ trái|" +
        "Cấm rẽ phải|Cấm quay đầu|Cấm đi thẳng|Chỉ được đi thẳng|Chỉ được rẽ phải|Chỉ được rẽ trái|Làn ô tô|" +
        "Làn xe máy|Đường một chiều|Đường cấm|Cấm rẽ và quay đầu|Camera phạt nguội|Camera mô hình|" +
        "Camera dây an toàn|Camera khoảng cách|Camera làn xe buýt|Camera tiếng ồn|Camera biển STOP|" +
        "Động vật trên đường|Vật cản trên đường|Xác động vật|Ngập nước|Sương mù|Mưa đá|Tuyết|Mặt đường đóng băng|" +
        "Đường trơn|Gờ giảm tốc|Khu trường học|Nhập làn|Cua nguy hiểm|Đường phân nhánh|Đèn tín hiệu hỏng|" +
        "Người đi xe đạp|Xe ưu tiên|Cảnh báo an ninh|Cấm đi thẳng và rẽ phải|Cấm rẽ trái và quay đầu|" +
        "Cấm đi thẳng và rẽ trái|Cấm rẽ trái và rẽ phải|Ô tô cấm rẽ trái, quay đầu|Ô tô cấm rẽ phải, quay đầu|" +
        "Cấm rẽ phải và quay đầu|Ô tô cấm rẽ trái|Ô tô cấm rẽ phải|Ô tô cấm quay đầu|Đèn giao thông|" +
        "Thu hẹp làn trái|Thu hẹp làn phải|Thu hẹp lề đường|Cầu hẹp|Vạch giảm tốc|Vạch đi bộ").split('|')

    /** "Đèn giao thông" (HLP/1 type 75): shown on the map, never leads the notification. */
    const val TRAFFIC_LIGHT = 75

    fun label(type: Int): String = LABELS.getOrNull(type - 1) ?: "Cảnh báo phía trước"

    fun isCamera(type: Int) = type == 2 || type == 3 || type in 40..46

    fun line(a: WazeMod.Alert): String {
        val name = LABELS.getOrNull(a.type - 1) ?: "Cảnh báo phía trước"
        val extra = when {
            (a.type == 8 || a.type == 22) && a.value > 0 -> " ${a.value} km/h"
            a.type == 6 && a.delayMin > 0 -> " +${a.delayMin} phút"
            else -> ""
        }
        val far = if (a.distanceM >= 1000) "%.1f km".format(a.distanceM / 1000.0) else "${a.distanceM} m"
        return "$name$extra · $far"
    }
}

/** The two nearest alerts as small chips. Cameras in the warning color. */
@Composable
fun WazeAlertCards(alerts: List<WazeMod.Alert>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.End) {
        alerts.take(2).forEach { a ->
            val camera = WazeAlertText.isCamera(a.type)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (camera) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
                shadowElevation = 3.dp,
            ) {
                Text(
                    WazeAlertText.line(a),
                    Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (camera) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

/** The chips in the map's top-right corner, under the turn card while it is up. */
@Composable
fun BoxScope.WazeAlertCorner(alerts: List<WazeMod.Alert>, bannerBottomPx: Int, landscape: Boolean) {
    val under = bannerBottomPx > 0 && !landscape
    val top = with(LocalDensity.current) { bannerBottomPx.toDp() } + 8.dp
    Box(
        Modifier.align(Alignment.TopEnd).then(
            if (under) Modifier.padding(top = top, end = 12.dp)
            else Modifier.statusBarsPadding().padding(top = 12.dp, end = 12.dp),
        ),
    ) { WazeAlertCards(alerts) }
}
