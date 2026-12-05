/*
 * Copyright (C) 2011 Jason von Nieda <jason@vonnieda.org>
 * 
 * This file is part of OpenPnP.
 * 
 * OpenPnP is free software: you can redistribute it and/or modify it under the terms of the GNU
 * General Public License as published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 * 
 * OpenPnP is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even
 * the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General
 * Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License along with OpenPnP. If not, see
 * <http://www.gnu.org/licenses/>.
 * 
 * For more information about OpenPnP visit http://openpnp.org
 */

package org.openpnp.gui.components.reticle;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.util.prefs.Preferences;

import org.openpnp.model.Footprint;
import org.openpnp.model.Length;
import org.openpnp.model.LengthUnit;

public class FootprintReticle implements Reticle {
    /**
     * How the footprint overlay is drawn. The defaults reproduce the original look: all pads,
     * including the marked (pin 1) pad, as a yellow outline.
     */
    public static class Style {
        public static final Color DEFAULT_PAD_COLOR = Color.yellow;
        public static final Color DEFAULT_MARK_COLOR = Color.yellow;

        private static final String PAD_COLOR = ".padColor";
        private static final String MARK_COLOR = ".markColor";
        private static final String PAD_FILLED = ".padFilled";
        private static final String MARK_FILLED = ".markFilled";

        private Color padColor = DEFAULT_PAD_COLOR;
        private Color markColor = DEFAULT_MARK_COLOR;
        private boolean padFilled = false;
        private boolean markFilled = false;

        public Color getPadColor() {
            return padColor;
        }

        public void setPadColor(Color padColor) {
            this.padColor = padColor;
        }

        public Color getMarkColor() {
            return markColor;
        }

        public void setMarkColor(Color markColor) {
            this.markColor = markColor;
        }

        public boolean isPadFilled() {
            return padFilled;
        }

        public void setPadFilled(boolean padFilled) {
            this.padFilled = padFilled;
        }

        public boolean isMarkFilled() {
            return markFilled;
        }

        public void setMarkFilled(boolean markFilled) {
            this.markFilled = markFilled;
        }

        /**
         * Loads the style from the preferences, using the defaults for any missing key.
         */
        public static Style load(Preferences prefs, String keyPrefix) {
            Style style = new Style();
            style.padColor = new Color(prefs.getInt(keyPrefix + PAD_COLOR, DEFAULT_PAD_COLOR.getRGB()), true);
            style.markColor = new Color(prefs.getInt(keyPrefix + MARK_COLOR, DEFAULT_MARK_COLOR.getRGB()), true);
            style.padFilled = prefs.getBoolean(keyPrefix + PAD_FILLED, false);
            style.markFilled = prefs.getBoolean(keyPrefix + MARK_FILLED, false);
            return style;
        }

        public void save(Preferences prefs, String keyPrefix) {
            prefs.putInt(keyPrefix + PAD_COLOR, padColor.getRGB());
            prefs.putInt(keyPrefix + MARK_COLOR, markColor.getRGB());
            prefs.putBoolean(keyPrefix + PAD_FILLED, padFilled);
            prefs.putBoolean(keyPrefix + MARK_FILLED, markFilled);
            try {
                prefs.flush();
            }
            catch (Exception e) {
                // ignore, like the other camera view preferences
            }
        }
    }

    private Footprint footprint;
    private Style style;

    public FootprintReticle(Footprint footprint) {
        this(footprint, new Style());
    }

    public FootprintReticle(Footprint footprint, Style style) {
        this.footprint = footprint;
        this.style = style;
    }

    public Style getStyle() {
        return style;
    }

    public void setStyle(Style style) {
        this.style = style;
    }

    @Override
    public void draw(Graphics2D g2d, LengthUnit cameraUnitsPerPixelUnits,
            double cameraUnitsPerPixelX, double cameraUnitsPerPixelY, double viewPortCenterX,
            double viewPortCenterY, int viewPortWidth, int viewPortHeight, double rotation) {

        g2d.setStroke(new BasicStroke(1f));
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Determine the scaling factor to go from Outline units to
        // Camera units.
        Length l = new Length(1, footprint.getUnits());
        l = l.convertToUnits(cameraUnitsPerPixelUnits);
        double unitScale = l.getValue();

        // Create a transform to scale the Shape by
        AffineTransform tx = new AffineTransform();

        tx.translate(viewPortCenterX, viewPortCenterY);
        // Left-hand coordinate system rotates positive clockwise, so we invert the value.
        tx.rotate(Math.toRadians(-rotation));

        // First we scale by units to convert the units and then we divide
        // by the camera X and Y units per pixels to get pixel locations.
        // Left-hand coordinate system, Y inverted.
        tx.scale(unitScale / cameraUnitsPerPixelX, -unitScale / cameraUnitsPerPixelY);

        // Transform the Shapes and draw them out. The marked (pin 1) pad is drawn last, in its
        // own style, so it stays visible on top.
        drawShape(g2d, tx.createTransformedShape(getPadsShape(false)),
                style.getPadColor(), style.isPadFilled());
        drawShape(g2d, tx.createTransformedShape(getPadsShape(true)),
                style.getMarkColor(), style.isMarkFilled());
    }

    private static void drawShape(Graphics2D g2d, Shape shape, Color color, boolean filled) {
        g2d.setColor(color);
        if (filled) {
            g2d.fill(shape);
        }
        g2d.draw(shape);
    }

    /**
     * @return The combined shape of all pads whose mark (pin 1) state equals marked.
     */
    private Shape getPadsShape(boolean marked) {
        Path2D.Double shape = new Path2D.Double();
        for (Footprint.Pad pad : footprint.getPads()) {
            if (pad.getMark() == marked) {
                shape.append(pad.getShape(), false);
            }
        }
        return shape;
    }
}
