package com.studyspace.constants;

public final class RoomConstants {

    private RoomConstants() {
    }

    /** 自习室状态：开放 */
    public static final String ROOM_STATUS_OPEN = "OPEN";

    /** 座位状态：空闲 */
    public static final String SEAT_STATUS_FREE = "FREE";

    /** 预约时段已开始，学生尚未签到。 */
    public static final String SEAT_STATUS_BOOKED = "BOOKED";

    /** 座位状态：使用中（已签到） */
    public static final String SEAT_STATUS_IN_USE = "IN_USE";

    /** 座位状态：停用（维修中，不参与查询和预约） */
    public static final String SEAT_STATUS_DISABLED = "DISABLED";

    /** 靠窗座位。 */
    public static final String SEAT_TYPE_WINDOW = "WINDOW";

    /** 带插座座位。 */
    public static final String SEAT_TYPE_POWER = "POWER";

    /** 座位类型：普通 */
    public static final String SEAT_TYPE_NORMAL = "NORMAL";
}
