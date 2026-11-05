package team.bjtuss.bjtuselfservice.classroom

/** Status codes and occupied colors match the school's classroom query legend. */
enum class SchoolUsage(val code: Int, val title: String, val argb: Long?) {
    FREE(0, "空闲", 0xFF34A853),
    COURSE(1, "排课", 0xFFE46868),
    RESCHEDULED(2, "调课", 0xFF9E6868),
    EXAM(3, "考试", 0xFF394ED6),
    LAB(4, "实验", 0xFF77BF6D),
    OTHER(5, "其他", 0xFFD8CC56),
    UNKNOWN(-1, "未知", null);

    companion object {
        fun from(code: Int?): SchoolUsage = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

internal val buildingOrder =
    listOf(
        "思源楼",
        "思源西楼",
        "思源东楼",
        "逸夫教学楼",
        "东区一教",
        "第八教学楼",
        "机械楼",
        "第十七号教学楼",
        "第九教学楼",
        "东区二教",
        "第五教学楼",
    )

internal fun resolveBuildingOrder(saved: List<String>): List<String> =
    (saved.filter { it in buildingOrder } + buildingOrder).distinct()

internal fun buildingAbbreviation(name: String): String =
    when (name) {
        "第十七号教学楼" -> "17"
        "第九教学楼" -> "9"
        "第八教学楼" -> "8"
        "第五教学楼" -> "5"
        "思源楼" -> "SY"
        "思源西楼" -> "SX"
        "思源东楼" -> "SD"
        "逸夫教学楼" -> "YF"
        "机械楼" -> "Z"
        "东区一教" -> "D1"
        "东区二教" -> "D2"
        else -> name.take(2)
    }

internal val schoolSlotLabels =
    listOf(
        "第1节 08:00-10:00",
        "第2节 10:00-12:20",
        "第3节 12:20-14:10",
        "第4节 14:10-16:10",
        "第5节 16:10-18:10",
        "第6节 19:00-21:00",
        "第7节 21:00-22:00",
    )

internal fun slotLabel(index: Int) = schoolSlotLabels.getOrNull(index) ?: "课间"
