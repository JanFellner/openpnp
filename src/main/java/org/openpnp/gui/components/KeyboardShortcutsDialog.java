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

package org.openpnp.gui.components;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.table.AbstractTableModel;

import org.openpnp.Translations;
import org.openpnp.gui.support.Hotkeys;

/**
 * Lets the user view and change the global keyboard shortcuts. Changes are applied when the dialog
 * is closed with OK. While the dialog is open, the global shortcuts are suspended by the caller, so
 * that recording a shortcut does not trigger it.
 */
@SuppressWarnings("serial")
public class KeyboardShortcutsDialog extends JDialog {
    /**
     * Swing default key bindings that a global shortcut would hide. Text components are not listed
     * because the global shortcuts are not active while a text component has the focus.
     */
    private static final String[][] SWING_INPUT_MAPS = {
            {"Table.ancestorInputMap", "KeyboardShortcutsDialog.Swing.Table"}, //$NON-NLS-1$ //$NON-NLS-2$
            {"TabbedPane.ancestorInputMap", "KeyboardShortcutsDialog.Swing.TabbedPane"}, //$NON-NLS-1$ //$NON-NLS-2$
            {"TabbedPane.focusInputMap", "KeyboardShortcutsDialog.Swing.TabbedPane"}, //$NON-NLS-1$ //$NON-NLS-2$
            {"List.focusInputMap", "KeyboardShortcutsDialog.Swing.List"}, //$NON-NLS-1$ //$NON-NLS-2$
            {"Tree.focusInputMap", "KeyboardShortcutsDialog.Swing.Tree"}, //$NON-NLS-1$ //$NON-NLS-2$
            {"ComboBox.ancestorInputMap", "KeyboardShortcutsDialog.Swing.ComboBox"}, //$NON-NLS-1$ //$NON-NLS-2$
    };

    private final Hotkeys hotkeys;
    private final JMenuBar menuBar;
    private final Map<Hotkeys.Entry, List<KeyStroke>> edits = new LinkedHashMap<>();
    private final ShortcutsTableModel tableModel = new ShortcutsTableModel();
    private final JTable table = new JTable(tableModel) {
        @Override
        public String getToolTipText(java.awt.event.MouseEvent event) {
            // Show the full text of cells that are too narrow.
            int row = rowAtPoint(event.getPoint());
            int column = columnAtPoint(event.getPoint());
            if (row < 0 || column < 0) {
                return null;
            }
            Object value = getValueAt(row, column);
            return value == null || value.toString().isEmpty() ? null : value.toString();
        }
    };
    private final JButton addButton;
    private final JButton clearButton;
    private final JButton resetButton;

    /**
     * Shows the dialog modally and applies the changes if the user presses OK.
     *
     * @param owner The parent window.
     * @param hotkeys The shortcuts to edit.
     * @param menuBar The main menu, to warn about shortcuts that would hide a menu shortcut. May be
     *        null.
     */
    public static void showDialog(Window owner, Hotkeys hotkeys, JMenuBar menuBar) {
        KeyboardShortcutsDialog dialog = new KeyboardShortcutsDialog(owner, hotkeys, menuBar);
        dialog.setVisible(true);
    }

    private KeyboardShortcutsDialog(Window owner, Hotkeys hotkeys, JMenuBar menuBar) {
        super(owner, Translations.getString("KeyboardShortcutsDialog.Title"), //$NON-NLS-1$
                ModalityType.APPLICATION_MODAL);
        this.hotkeys = hotkeys;
        this.menuBar = menuBar;
        for (Hotkeys.Entry entry : hotkeys.getEntries()) {
            edits.put(entry, new ArrayList<>(entry.getKeyStrokes()));
        }

        JPanel content = new JPanel(new BorderLayout(8, 8));
        content.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        setContentPane(content);

        content.add(new JLabel(Translations.getString("KeyboardShortcutsDialog.Info")), //$NON-NLS-1$
                BorderLayout.NORTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.getColumnModel().getColumn(0).setPreferredWidth(220);
        table.getColumnModel().getColumn(1).setPreferredWidth(260);
        table.getColumnModel().getColumn(2).setPreferredWidth(320);
        table.getSelectionModel().addListSelectionListener(e -> updateButtons());
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setPreferredSize(new java.awt.Dimension(820, 420));
        content.add(scrollPane, BorderLayout.CENTER);

        addButton = new JButton(Translations.getString("KeyboardShortcutsDialog.Button.Add")); //$NON-NLS-1$
        addButton.addActionListener(e -> addShortcut());
        clearButton = new JButton(Translations.getString("KeyboardShortcutsDialog.Button.Clear")); //$NON-NLS-1$
        clearButton.addActionListener(e -> {
            Hotkeys.Entry entry = getSelectedEntry();
            if (entry != null) {
                edits.get(entry).clear();
                tableModel.fireTableDataChanged();
                reselect(entry);
            }
        });
        resetButton = new JButton(Translations.getString("KeyboardShortcutsDialog.Button.Reset")); //$NON-NLS-1$
        resetButton.addActionListener(e -> {
            Hotkeys.Entry entry = getSelectedEntry();
            if (entry != null) {
                edits.put(entry, new ArrayList<>(entry.getDefaults()));
                tableModel.fireTableDataChanged();
                reselect(entry);
            }
        });
        JButton resetAllButton =
                new JButton(Translations.getString("KeyboardShortcutsDialog.Button.ResetAll")); //$NON-NLS-1$
        resetAllButton.addActionListener(e -> {
            for (Hotkeys.Entry entry : edits.keySet()) {
                edits.put(entry, new ArrayList<>(entry.getDefaults()));
            }
            tableModel.fireTableDataChanged();
        });
        JButton okButton = new JButton(Translations.getString("General.Ok")); //$NON-NLS-1$
        okButton.addActionListener(e -> {
            hotkeys.setKeyStrokes(edits);
            dispose();
        });
        JButton cancelButton = new JButton(Translations.getString("General.Cancel")); //$NON-NLS-1$
        cancelButton.addActionListener(e -> dispose());

        JPanel editButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        editButtons.add(addButton);
        editButtons.add(clearButton);
        editButtons.add(resetButton);
        editButtons.add(resetAllButton);
        JPanel closeButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        closeButtons.add(okButton);
        closeButtons.add(cancelButton);
        JPanel buttons = new JPanel(new BorderLayout());
        buttons.add(editButtons, BorderLayout.WEST);
        buttons.add(closeButtons, BorderLayout.EAST);
        content.add(buttons, BorderLayout.SOUTH);

        getRootPane().setDefaultButton(okButton);
        updateButtons();
        pack();
        setLocationRelativeTo(owner);
    }

    private Hotkeys.Entry getSelectedEntry() {
        int row = table.getSelectedRow();
        if (row < 0) {
            return null;
        }
        return hotkeys.getEntries().get(table.convertRowIndexToModel(row));
    }

    private void reselect(Hotkeys.Entry entry) {
        int row = table.convertRowIndexToView(hotkeys.getEntries().indexOf(entry));
        table.getSelectionModel().setSelectionInterval(row, row);
    }

    private void updateButtons() {
        boolean selected = getSelectedEntry() != null;
        addButton.setEnabled(selected);
        clearButton.setEnabled(selected);
        resetButton.setEnabled(selected);
    }

    private void addShortcut() {
        Hotkeys.Entry entry = getSelectedEntry();
        if (entry == null) {
            return;
        }
        KeyStroke keyStroke = CaptureDialog.capture(this, entry, this::findConflicts);
        if (keyStroke == null) {
            return;
        }
        // A shortcut can only trigger one action: take it away from any other entry.
        for (Map.Entry<Hotkeys.Entry, List<KeyStroke>> e : edits.entrySet()) {
            if (e.getKey() != entry) {
                e.getValue().remove(keyStroke);
            }
        }
        List<KeyStroke> list = edits.get(entry);
        if (!list.contains(keyStroke)) {
            list.add(keyStroke);
        }
        tableModel.fireTableDataChanged();
        reselect(entry);
    }

    /**
     * @return Human readable descriptions of what the KeyStroke conflicts with, empty if nothing.
     */
    List<String> findConflicts(KeyStroke keyStroke, Hotkeys.Entry self) {
        List<String> conflicts = new ArrayList<>();
        for (Map.Entry<Hotkeys.Entry, List<KeyStroke>> e : edits.entrySet()) {
            if (e.getKey() != self && e.getValue().contains(keyStroke)) {
                conflicts.add(String.format(
                        Translations.getString("KeyboardShortcutsDialog.Conflict.Shortcut"), //$NON-NLS-1$
                        e.getKey().getLabel()));
            }
        }
        String menuItem = findMenuItem(menuBar, keyStroke);
        if (menuItem != null) {
            conflicts.add(String.format(
                    Translations.getString("KeyboardShortcutsDialog.Conflict.Menu"), menuItem)); //$NON-NLS-1$
        }
        List<String> swingComponents = new ArrayList<>();
        for (String[] map : SWING_INPUT_MAPS) {
            Object inputMap = UIManager.get(map[0]);
            if (inputMap instanceof InputMap && ((InputMap) inputMap).get(keyStroke) != null) {
                String name = Translations.getString(map[1]);
                if (!swingComponents.contains(name)) {
                    swingComponents.add(name);
                }
            }
        }
        if (!swingComponents.isEmpty()) {
            conflicts.add(String.format(
                    Translations.getString("KeyboardShortcutsDialog.Conflict.Swing"), //$NON-NLS-1$
                    String.join(", ", swingComponents))); //$NON-NLS-1$
        }
        if (!Hotkeys.hasSafeModifier(keyStroke)) {
            conflicts.add(Translations.getString("KeyboardShortcutsDialog.Conflict.NoModifier")); //$NON-NLS-1$
        }
        return conflicts;
    }

    private static String findMenuItem(Component component, KeyStroke keyStroke) {
        if (component == null) {
            return null;
        }
        if (component instanceof JMenu) {
            for (Component child : ((JMenu) component).getMenuComponents()) {
                String found = findMenuItem(child, keyStroke);
                if (found != null) {
                    return ((JMenu) component).getText() + " > " + found; //$NON-NLS-1$
                }
            }
            return null;
        }
        if (component instanceof JMenuItem) {
            JMenuItem item = (JMenuItem) component;
            return keyStroke.equals(item.getAccelerator()) ? item.getText() : null;
        }
        if (component instanceof JComponent) {
            for (Component child : ((JComponent) component).getComponents()) {
                String found = findMenuItem(child, keyStroke);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private class ShortcutsTableModel extends AbstractTableModel {
        private final String[] columns = {
                Translations.getString("KeyboardShortcutsDialog.Column.Action"), //$NON-NLS-1$
                Translations.getString("KeyboardShortcutsDialog.Column.Shortcuts"), //$NON-NLS-1$
                Translations.getString("KeyboardShortcutsDialog.Column.Notes"), //$NON-NLS-1$
        };

        @Override
        public int getRowCount() {
            return hotkeys.getEntries().size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Object getValueAt(int row, int column) {
            Hotkeys.Entry entry = hotkeys.getEntries().get(row);
            List<KeyStroke> keyStrokes = edits.get(entry);
            switch (column) {
                case 0:
                    return entry.getLabel();
                case 1:
                    return Hotkeys.toDisplayString(keyStrokes);
                default:
                    List<String> notes = new ArrayList<>();
                    for (KeyStroke keyStroke : keyStrokes) {
                        for (String conflict : findConflicts(keyStroke, entry)) {
                            notes.add(Hotkeys.toDisplayString(keyStroke) + ": " + conflict); //$NON-NLS-1$
                        }
                    }
                    return String.join("; ", notes); //$NON-NLS-1$
            }
        }
    }

    interface ConflictFinder {
        List<String> findConflicts(KeyStroke keyStroke, Hotkeys.Entry self);
    }

    /**
     * Small modal dialog that records the next key combination.
     */
    private static class CaptureDialog extends JDialog {
        private KeyStroke keyStroke;
        private KeyStroke result;
        private final JLabel keyLabel = new JLabel(" ", SwingConstants.CENTER); //$NON-NLS-1$
        private final JLabel conflictsLabel = new JLabel(" "); //$NON-NLS-1$
        private final JButton okButton;

        static KeyStroke capture(Window owner, Hotkeys.Entry entry, ConflictFinder finder) {
            CaptureDialog dialog = new CaptureDialog(owner, entry, finder);
            dialog.setVisible(true);
            return dialog.result;
        }

        private CaptureDialog(Window owner, Hotkeys.Entry entry, ConflictFinder finder) {
            super(owner, Translations.getString("KeyboardShortcutsDialog.Capture.Title") //$NON-NLS-1$
                    + ": " + entry.getLabel(), ModalityType.APPLICATION_MODAL); //$NON-NLS-1$

            JPanel content = new JPanel(new BorderLayout(8, 8));
            content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
            setContentPane(content);
            content.add(new JLabel(Translations.getString("KeyboardShortcutsDialog.Capture.Prompt")), //$NON-NLS-1$
                    BorderLayout.NORTH);
            keyLabel.setFont(keyLabel.getFont().deriveFont(Font.BOLD, keyLabel.getFont().getSize2D() * 1.6f));
            content.add(keyLabel, BorderLayout.CENTER);

            okButton = new JButton(Translations.getString("General.Ok")); //$NON-NLS-1$
            okButton.setEnabled(false);
            okButton.setFocusable(false);
            okButton.addActionListener(e -> {
                result = keyStroke;
                dispose();
            });
            JButton cancelButton = new JButton(Translations.getString("General.Cancel")); //$NON-NLS-1$
            cancelButton.setFocusable(false);
            cancelButton.addActionListener(e -> dispose());
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            buttons.add(okButton);
            buttons.add(cancelButton);
            JPanel south = new JPanel(new BorderLayout(4, 8));
            south.add(conflictsLabel, BorderLayout.CENTER);
            south.add(buttons, BorderLayout.SOUTH);
            content.add(south, BorderLayout.SOUTH);

            // Record every key press while this dialog is active, including Tab and Enter.
            KeyEventDispatcher dispatcher = e -> {
                if (!isActive() || e.getID() != KeyEvent.KEY_PRESSED) {
                    return isActive();
                }
                int code = e.getKeyCode();
                if (code == KeyEvent.VK_ESCAPE && e.getModifiersEx() == 0) {
                    dispose();
                    return true;
                }
                if (isModifierOnly(code)) {
                    return true;
                }
                keyStroke = KeyStroke.getKeyStroke(code, e.getModifiersEx());
                keyLabel.setText(Hotkeys.toDisplayString(keyStroke));
                List<String> conflicts = finder.findConflicts(keyStroke, entry);
                if (conflicts.isEmpty()) {
                    conflictsLabel.setText(" "); //$NON-NLS-1$
                }
                else {
                    StringBuilder html = new StringBuilder("<html>"); //$NON-NLS-1$
                    for (String conflict : conflicts) {
                        html.append("&#9888; ").append(escapeHtml(conflict)).append("<br>"); //$NON-NLS-1$ //$NON-NLS-2$
                    }
                    conflictsLabel.setText(html.append("</html>").toString()); //$NON-NLS-1$
                }
                okButton.setEnabled(true);
                pack();
                return true;
            };
            KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(dispatcher);
            addWindowListener(new java.awt.event.WindowAdapter() {
                @Override
                public void windowClosed(java.awt.event.WindowEvent e) {
                    KeyboardFocusManager.getCurrentKeyboardFocusManager()
                            .removeKeyEventDispatcher(dispatcher);
                }
            });

            setMinimumSize(new java.awt.Dimension(420, 0));
            pack();
            setLocationRelativeTo(owner);
        }

        private static boolean isModifierOnly(int code) {
            return code == KeyEvent.VK_SHIFT || code == KeyEvent.VK_CONTROL
                    || code == KeyEvent.VK_ALT || code == KeyEvent.VK_ALT_GRAPH
                    || code == KeyEvent.VK_META || code == KeyEvent.VK_WINDOWS
                    || code == KeyEvent.VK_CAPS_LOCK || code == KeyEvent.VK_NUM_LOCK
                    || code == KeyEvent.VK_UNDEFINED;
        }

        private static String escapeHtml(String text) {
            return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$ //$NON-NLS-5$ //$NON-NLS-6$
        }
    }
}
