package com.kayde.quizrenderer.ui.theme;

import com.formdev.flatlaf.FlatLaf;

import java.util.Enumeration;
import java.util.Properties;

/**
 * The VATSIM Radar skin: a dark FlatLaf theme driven by
 * RadarTheme.properties next to this class.
 */
public class RadarTheme extends FlatLaf {

    public static final String NAME = "Radar";

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public String getDescription() {
        return "VATSIM Radar skin for Quiz Renderer";
    }

    @Override
    public boolean isDark() {
        return true;
    }

    @Override
    protected Properties getAdditionalDefaults() {
        Properties props = new Properties();
        try {
            var in = RadarTheme.class.getResourceAsStream("RadarTheme.properties");
            if (in != null) {
                props.load(in);
                in.close();
            }
        } catch (Exception ignored) {
        }
        return props;
    }
}
