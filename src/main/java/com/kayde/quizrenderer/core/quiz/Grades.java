package com.kayde.quizrenderer.core.quiz;

import com.kayde.quizrenderer.core.i18n.I18n;

import java.awt.Color;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

/**
 * Polytechnic grading scale (lib/grades.ts): a 0–100 score maps to a letter
 * grade with description, grade point and a colour for badges and legends.
 */
public final class Grades {

    public record GradeBand(String grade, String description, Double gradePoint,
                            Integer minScore, Color color) {

        /** Stable ascii id of the band, the key of its translated description. */
        public String id() {
            return grade.toLowerCase(Locale.ROOT).replace("+", "_plus");
        }

        /** The band's description in the interface language. */
        public String localizedDescription() {
            return I18n.tr("grade.desc." + id());
        }

        /** The grade point in the interface language's number format; empty when there is none. */
        public String localizedGradePoint() {
            return gradePoint == null
                    ? "" : NumberFormat.getInstance(I18n.locale()).format(gradePoint);
        }

        public String rangeLabel() {
            if (minScore == null) return I18n.tr("grade.range.na");
            if ("Distinction".equals(grade)) return "85–100";
            if ("F".equals(grade)) return "0–49";
            return minScore + "–" + (minScore + 4);
        }
    }

    /** Score-derived bands, highest first. */
    public static final List<GradeBand> SCALE = List.of(
            new GradeBand("Distinction", "Distinction", 4.0, 85, new Color(0x8B5CF6)),
            new GradeBand("A", "Excellent", 4.0, 80, new Color(0x10B981)),
            new GradeBand("B+", "Very Good", 3.5, 75, new Color(0x22C55E)),
            new GradeBand("B", "Very Good", 3.0, 70, new Color(0x14B8A6)),
            new GradeBand("C+", "Good", 2.5, 65, new Color(0x3B82F6)),
            new GradeBand("C", "Good", 2.0, 60, new Color(0x06B6D4)),
            new GradeBand("D+", "Credit", 1.5, 55, new Color(0xF59E0B)),
            new GradeBand("D", "Credit", 1.0, 50, new Color(0xF97316)),
            new GradeBand("F", "Fail", 0.0, 0, new Color(0xEF4444)));

    /** Administrative grades shown in the legend only (not score-derived). */
    public static final List<GradeBand> ADMIN_GRADES = List.of(
            new GradeBand("PWCom", "Pass with Commendation", null, null, new Color(0x94A3B8)),
            new GradeBand("P", "Non-Graded Pass", 1.0, null, new Color(0x94A3B8)),
            new GradeBand("XM", "Absence approved by the Polytechnic", null, null, new Color(0x94A3B8)));

    private Grades() {}

    public static GradeBand forScore(double score) {
        double s = Math.max(0, Math.min(100, score));
        for (GradeBand g : SCALE) {
            if (s >= g.minScore()) return g;
        }
        return SCALE.get(SCALE.size() - 1);
    }
}
