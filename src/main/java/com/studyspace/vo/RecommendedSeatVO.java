package com.studyspace.vo;

import lombok.Data;
import java.util.List;

@Data
public class RecommendedSeatVO {
    private Long id;
    private String seatNo;
    private Integer rowNo;
    private Integer colNo;
    private String seatType;
    private double preferenceScore;
    private int timeScore;
    private double score;
    private List<String> reasons;

    public static int compareScores(RecommendedSeatVO first, RecommendedSeatVO second) {
        int order = Double.compare(second.score, first.score);
        if (order != 0) return order;
        order = Integer.compare(second.timeScore, first.timeScore);
        if (order != 0) return order;
        order = Double.compare(second.preferenceScore, first.preferenceScore);
        if (order != 0) return order;
        return first.seatNo.compareTo(second.seatNo);
    }
}
