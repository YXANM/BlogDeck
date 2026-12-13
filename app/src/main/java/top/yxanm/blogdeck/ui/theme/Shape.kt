package top.yxanm.blogdeck.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val DeckShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

/** 尺寸常量，避免各处散落魔法数字 */
object Dimens {
    val screenPadding = 16.dp
    val cardPadding = 14.dp
    val cardRadius = 14.dp
    val inputRadius = 12.dp
    val listRowHeight = 60.dp
    val fabSize = 56.dp
    val hairline = 1.dp
    val sectionGap = 18.dp
    val itemGap = 10.dp
}