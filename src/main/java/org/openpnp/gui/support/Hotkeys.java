/*
 * Copyright (C) 2026 JanFellner <53753460+JanFellner@users.noreply.github.com>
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

package org.openpnp.gui.support;

import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.prefs.Preferences;

import javax.swing.Action;
import javax.swing.KeyStroke;

import org.pmw.tinylog.Logger;

/**
 * Registry of the global keyboard shortcuts (hotkeys). Each entry binds an Action to any number of
 * KeyStrokes. The defaults are defined in code; user changes are stored in the Preferences, and
 * only for entries that differ from their defaults, so that improved defaults in later versions
 * still reach users who never changed that entry.
 */
public class Hotkeys {
    private static final String PREF_PREFIX = "Hotkeys."; //$NON-NLS-1$
    private static final String SEPARATOR = ";"; //$NON-NLS-1$

    public static class Entry {
        private final String id;
        private final String label;
        private final Action action;
        private final List<KeyStroke> defaults;
        private List<KeyStroke> keyStrokes;

        private Entry(String id, String label, Action action, List<KeyStroke> defaults) {
            this.id = id;
            this.label = label;
            this.action = action;
            this.defaults = Collections.unmodifiableList(new ArrayList<>(defaults));
            this.keyStrokes = new ArrayList<>(defaults);
        }

        public String getId() {
            return id;
        }

        public String getLabel() {
            return label;
        }

        public Action getAction() {
            return action;
        }

        public List<KeyStroke> getDefaults() {
            return defaults;
        }

        public List<KeyStroke> getKeyStrokes() {
            return Collections.unmodifiableList(keyStrokes);
        }

        public boolean isDefault() {
            return keyStrokes.equals(defaults);
        }
    }

    private final Map<KeyStroke, Action> hotkeyActionMap;
    private final Preferences prefs;
    private final List<Entry> entries = new ArrayList<>();
    /** The KeyStrokes this registry has put into the hotkeyActionMap, to remove them again. */
    private final Map<KeyStroke, Action> applied = new HashMap<>();

    /**
     * @param hotkeyActionMap The map the global key dispatcher looks up. Other code (e.g. startup
     *        scripts) may put its own entries into it, these are left alone by apply().
     * @param prefs Where user changes are stored.
     */
    public Hotkeys(Map<KeyStroke, Action> hotkeyActionMap, Preferences prefs) {
        this.hotkeyActionMap = hotkeyActionMap;
        this.prefs = prefs;
    }

    /**
     * Registers an entry with its default KeyStrokes. Call load() and apply() after registering all
     * entries.
     */
    public Entry register(String id, String label, Action action, KeyStroke... defaults) {
        List<KeyStroke> list = new ArrayList<>();
        Collections.addAll(list, defaults);
        Entry entry = new Entry(id, label, action, list);
        entries.add(entry);
        return entry;
    }

    public List<Entry> getEntries() {
        return Collections.unmodifiableList(entries);
    }

    public Entry getEntry(String id) {
        for (Entry entry : entries) {
            if (entry.id.equals(id)) {
                return entry;
            }
        }
        return null;
    }

    /**
     * Loads the user's KeyStrokes from the Preferences. Entries without a stored value keep their
     * defaults.
     */
    public void load() {
        for (Entry entry : entries) {
            String value = prefs.get(PREF_PREFIX + entry.id, null);
            if (value == null) {
                entry.keyStrokes = new ArrayList<>(entry.defaults);
            }
            else {
                entry.keyStrokes = parse(value);
            }
        }
    }

    /**
     * Sets the KeyStrokes of the given entries, saves them and applies them. Entries not in the
     * map are unchanged.
     */
    public void setKeyStrokes(Map<Entry, List<KeyStroke>> changes) {
        for (Map.Entry<Entry, List<KeyStroke>> change : changes.entrySet()) {
            Entry entry = change.getKey();
            entry.keyStrokes = new ArrayList<>(change.getValue());
            if (entry.isDefault()) {
                prefs.remove(PREF_PREFIX + entry.id);
            }
            else {
                prefs.put(PREF_PREFIX + entry.id, format(entry.keyStrokes));
            }
        }
        try {
            prefs.flush();
        }
        catch (Exception e) {
            Logger.warn(e, "Could not save the keyboard shortcuts."); //$NON-NLS-1$
        }
        apply();
    }

    /**
     * Puts the current KeyStrokes into the hotkeyActionMap. KeyStrokes that this registry put there
     * before are removed first, unless someone else has bound them to another Action since.
     */
    public void apply() {
        for (Map.Entry<KeyStroke, Action> e : applied.entrySet()) {
            if (hotkeyActionMap.get(e.getKey()) == e.getValue()) {
                hotkeyActionMap.remove(e.getKey());
            }
        }
        applied.clear();
        for (Entry entry : entries) {
            for (KeyStroke keyStroke : entry.keyStrokes) {
                hotkeyActionMap.put(keyStroke, entry.action);
                applied.put(keyStroke, entry.action);
            }
        }
    }

    /**
     * @return true if the KeyStroke uses Ctrl, Alt or Meta, or is a function key. Other keys would
     *         trigger while typing in tables and lists.
     */
    public static boolean hasSafeModifier(KeyStroke keyStroke) {
        int mods = keyStroke.getModifiers();
        int mask = KeyEvent.CTRL_DOWN_MASK | KeyEvent.ALT_DOWN_MASK | KeyEvent.META_DOWN_MASK
                | KeyEvent.CTRL_MASK | KeyEvent.ALT_MASK | KeyEvent.META_MASK;
        int code = keyStroke.getKeyCode();
        boolean functionKey = (code >= KeyEvent.VK_F1 && code <= KeyEvent.VK_F12)
                || (code >= KeyEvent.VK_F13 && code <= KeyEvent.VK_F24);
        return (mods & mask) != 0 || functionKey;
    }

    /**
     * @return A human readable text such as "Ctrl+Shift+Up".
     */
    public static String toDisplayString(KeyStroke keyStroke) {
        String mods = KeyEvent.getModifiersExText(toExtendedModifiers(keyStroke.getModifiers()));
        String key = KeyEvent.getKeyText(keyStroke.getKeyCode());
        return mods.isEmpty() ? key : mods + "+" + key; //$NON-NLS-1$
    }

    public static String toDisplayString(List<KeyStroke> keyStrokes) {
        StringBuilder sb = new StringBuilder();
        for (KeyStroke keyStroke : keyStrokes) {
            if (sb.length() > 0) {
                sb.append(", "); //$NON-NLS-1$
            }
            sb.append(toDisplayString(keyStroke));
        }
        return sb.toString();
    }

    private static int toExtendedModifiers(int mods) {
        // KeyStroke keeps both the old and the extended modifier bits; getModifiersExText() only
        // understands the extended ones.
        int ex = mods & (KeyEvent.SHIFT_DOWN_MASK | KeyEvent.CTRL_DOWN_MASK | KeyEvent.META_DOWN_MASK
                | KeyEvent.ALT_DOWN_MASK | KeyEvent.ALT_GRAPH_DOWN_MASK);
        if ((mods & KeyEvent.SHIFT_MASK) != 0) {
            ex |= KeyEvent.SHIFT_DOWN_MASK;
        }
        if ((mods & KeyEvent.CTRL_MASK) != 0) {
            ex |= KeyEvent.CTRL_DOWN_MASK;
        }
        if ((mods & KeyEvent.META_MASK) != 0) {
            ex |= KeyEvent.META_DOWN_MASK;
        }
        if ((mods & KeyEvent.ALT_MASK) != 0) {
            ex |= KeyEvent.ALT_DOWN_MASK;
        }
        return ex;
    }

    static String format(List<KeyStroke> keyStrokes) {
        StringBuilder sb = new StringBuilder();
        for (KeyStroke keyStroke : keyStrokes) {
            if (sb.length() > 0) {
                sb.append(SEPARATOR);
            }
            sb.append(keyStroke.toString());
        }
        return sb.toString();
    }

    static List<KeyStroke> parse(String value) {
        List<KeyStroke> list = new ArrayList<>();
        for (String part : value.split(SEPARATOR)) {
            part = part.trim();
            if (part.isEmpty()) {
                continue;
            }
            KeyStroke keyStroke = KeyStroke.getKeyStroke(part);
            if (keyStroke == null) {
                Logger.warn("Ignoring unknown keyboard shortcut \"{}\".", part); //$NON-NLS-1$
            }
            else {
                list.add(keyStroke);
            }
        }
        return list;
    }
}
