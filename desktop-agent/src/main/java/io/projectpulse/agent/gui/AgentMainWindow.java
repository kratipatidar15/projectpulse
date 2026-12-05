package io.projectpulse.agent.gui;

import io.projectpulse.agent.model.AgentConfig;
import io.projectpulse.agent.model.TrackedEvent;
import io.projectpulse.agent.net.BackendApiClient;
import io.projectpulse.agent.queue.OfflineEventQueue;
import io.projectpulse.agent.watcher.FileSystemWatcherService;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.File;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class AgentMainWindow extends JFrame {

    private final AgentConfig config;
    private final OfflineEventQueue eventQueue;
    private BackendApiClient apiClient;
    private FileSystemWatcherService watcherService;

    // UI Components
    private JTextField serverUrlField;
    private JTextField emailField;
    private JPasswordField passwordField;
    private JButton loginButton;
    private JLabel authStatusLabel;

    private JComboBox<OrgItem> orgComboBox;
    private JComboBox<ProjectItem> projectComboBox;
    private JTextField dirPathField;
    private JButton browseButton;
    private JCheckBox consentCheckBox;
    private JButton toggleWatchButton;
    private JLabel statusBadge;

    private JLabel statCapturedLabel;
    private JLabel statUploadedLabel;
    private JLabel statQueuedLabel;

    private DefaultTableModel tableModel;
    private JTable eventTable;

    private long totalCaptured = 0;
    private long totalUploaded = 0;
    private final Map<String, TrackedEvent> pendingRowIds = new ConcurrentHashMap<>();
    private final List<String> rowEventIds = new ArrayList<>();
    private volatile boolean suppressOrgEvents = false;

    private final ScheduledExecutorService syncExecutor = Executors.newSingleThreadScheduledExecutor();

    public AgentMainWindow(AgentConfig config, OfflineEventQueue eventQueue) {
        this.config = config;
        this.eventQueue = eventQueue;
        this.apiClient = new BackendApiClient(config.getServerUrl(), config.getAuthToken());

        initUi();
        startPeriodicSync();
    }

    private void initUi() {
        setTitle("ProjectPulse Desktop Tracking Agent - v1.0");
        setSize(980, 700);
        setMinimumSize(new Dimension(840, 580));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JPanel mainPanel = new JPanel(new BorderLayout(12, 12));
        mainPanel.setBorder(new EmptyBorder(16, 16, 16, 16));
        mainPanel.setBackground(new Color(248, 250, 252));

        mainPanel.add(buildTopPanel(), BorderLayout.NORTH);
        mainPanel.add(buildCenterPanel(), BorderLayout.CENTER);
        mainPanel.add(buildBottomPanel(), BorderLayout.SOUTH);

        setContentPane(mainPanel);

        serverUrlField.setText(config.getServerUrl());
        dirPathField.setText(config.getMonitoredDirectory());
        statQueuedLabel.setText("Queued Offline: " + eventQueue.size());
    }

    private JPanel buildTopPanel() {
        JPanel container = new JPanel(new GridLayout(3, 1, 8, 8));
        container.setOpaque(false);

        // Row 1: Connection & Login (no hardcoded credentials)
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));
        row1.setBackground(Color.WHITE);
        row1.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 232, 240), 1),
                new EmptyBorder(8, 12, 8, 12)
        ));

        row1.add(new JLabel("Server:"));
        serverUrlField = new JTextField("http://localhost:8080", 18);
        row1.add(serverUrlField);

        row1.add(new JLabel("Email:"));
        emailField = new JTextField(15);
        emailField.setToolTipText("Enter your ProjectPulse account email");
        row1.add(emailField);

        row1.add(new JLabel("Password:"));
        passwordField = new JPasswordField(12);
        passwordField.setToolTipText("Enter your ProjectPulse password");
        row1.add(passwordField);

        loginButton = new JButton("Connect & Login");
        loginButton.setBackground(new Color(79, 70, 229));
        loginButton.setForeground(Color.WHITE);
        loginButton.setFocusPainted(false);
        loginButton.addActionListener(e -> performLogin());
        row1.add(loginButton);

        authStatusLabel = new JLabel("Not authenticated");
        authStatusLabel.setForeground(new Color(100, 116, 139));
        row1.add(authStatusLabel);

        // Row 2: Organization, Project & Directory Controls
        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));
        row2.setBackground(Color.WHITE);
        row2.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 232, 240), 1),
                new EmptyBorder(8, 12, 8, 12)
        ));

        row2.add(new JLabel("Workspace:"));
        orgComboBox = new JComboBox<>();
        orgComboBox.setPreferredSize(new Dimension(170, 26));
        orgComboBox.addActionListener(e -> {
            if (!suppressOrgEvents) {
                OrgItem selected = (OrgItem) orgComboBox.getSelectedItem();
                if (selected != null) {
                    loadProjects(selected.id);
                }
            }
        });
        row2.add(orgComboBox);

        row2.add(new JLabel("Project:"));
        projectComboBox = new JComboBox<>();
        projectComboBox.setPreferredSize(new Dimension(190, 26));
        row2.add(projectComboBox);

        row2.add(new JLabel("Folder:"));
        dirPathField = new JTextField(18);
        dirPathField.setEditable(false);
        row2.add(dirPathField);

        browseButton = new JButton("Browse...");
        browseButton.addActionListener(e -> selectFolder());
        row2.add(browseButton);

        toggleWatchButton = new JButton("Start Tracking");
        toggleWatchButton.setBackground(new Color(16, 185, 129));
        toggleWatchButton.setForeground(Color.WHITE);
        toggleWatchButton.setFocusPainted(false);
        toggleWatchButton.setEnabled(false);
        toggleWatchButton.addActionListener(e -> toggleTracking());
        row2.add(toggleWatchButton);

        statusBadge = new JLabel("● IDLE");
        statusBadge.setFont(new Font("Segoe UI", Font.BOLD, 12));
        statusBadge.setForeground(new Color(148, 163, 184));
        row2.add(statusBadge);

        // Row 3: Explicit Consent & Privacy Notice
        JPanel row3 = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        row3.setBackground(new Color(241, 245, 249));
        row3.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(203, 213, 225), 1),
                new EmptyBorder(6, 12, 6, 12)
        ));
        consentCheckBox = new JCheckBox(
                "I explicitly authorize monitoring the selected local folder. Only file metadata (path, size, event type, timestamp) is sent; file contents are NEVER uploaded."
        );
        consentCheckBox.setOpaque(false);
        consentCheckBox.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        consentCheckBox.addActionListener(e -> updateStartButtonState());
        row3.add(consentCheckBox);

        container.add(row1);
        container.add(row2);
        container.add(row3);
        return container;
    }

    private JPanel buildCenterPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(Color.WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 232, 240), 1),
                new EmptyBorder(10, 10, 10, 10)
        ));

        JLabel title = new JLabel("Live File System Event Stream");
        title.setFont(new Font("Segoe UI", Font.BOLD, 14));
        title.setBorder(new EmptyBorder(0, 0, 8, 0));
        panel.add(title, BorderLayout.NORTH);

        String[] columns = {"Timestamp", "Action", "Relative File Path", "Size (bytes)", "Status"};
        tableModel = new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        eventTable = new JTable(tableModel);
        eventTable.setRowHeight(24);
        eventTable.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        eventTable.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        eventTable.getColumnModel().getColumn(0).setPreferredWidth(120);
        eventTable.getColumnModel().getColumn(1).setPreferredWidth(80);
        eventTable.getColumnModel().getColumn(2).setPreferredWidth(440);
        eventTable.getColumnModel().getColumn(3).setPreferredWidth(100);
        eventTable.getColumnModel().getColumn(4).setPreferredWidth(110);

        JScrollPane scrollPane = new JScrollPane(eventTable);
        panel.add(scrollPane, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildBottomPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);

        JPanel statsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 20, 5));
        statsRow.setOpaque(false);

        statCapturedLabel = new JLabel("Captured: 0");
        statCapturedLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        statUploadedLabel = new JLabel("Uploaded: 0");
        statUploadedLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        statUploadedLabel.setForeground(new Color(16, 185, 129));
        statQueuedLabel = new JLabel("Queued Offline: 0");
        statQueuedLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        statQueuedLabel.setForeground(new Color(234, 88, 12));

        statsRow.add(statCapturedLabel);
        statsRow.add(statUploadedLabel);
        statsRow.add(statQueuedLabel);

        JLabel deviceLabel = new JLabel("Device ID: " + config.getDeviceIdentifier());
        deviceLabel.setForeground(new Color(148, 163, 184));
        deviceLabel.setFont(new Font("Segoe UI", Font.PLAIN, 11));

        panel.add(statsRow, BorderLayout.WEST);
        panel.add(deviceLabel, BorderLayout.EAST);
        return panel;
    }

    private void updateStartButtonState() {
        boolean isWatching = watcherService != null && watcherService.isRunning();
        if (isWatching) {
            toggleWatchButton.setEnabled(true);
            return;
        }
        boolean hasToken = apiClient.getAuthToken() != null && !apiClient.getAuthToken().isBlank();
        boolean hasDir = dirPathField.getText() != null && !dirPathField.getText().trim().isEmpty();
        boolean hasProject = projectComboBox.getSelectedItem() != null;
        boolean hasConsent = consentCheckBox.isSelected();
        toggleWatchButton.setEnabled(hasToken && hasDir && hasProject && hasConsent);
    }

    private void performLogin() {
        String url = serverUrlField.getText().trim();
        String email = emailField.getText().trim();
        String pwd = new String(passwordField.getPassword());

        if (email.isEmpty() || pwd.isEmpty()) {
            authStatusLabel.setText("Enter email & password");
            authStatusLabel.setForeground(new Color(239, 68, 68));
            return;
        }

        loginButton.setEnabled(false);
        authStatusLabel.setText("Connecting...");

        SwingWorker<Map<String, Object>, Void> worker = new SwingWorker<>() {
            @Override
            protected Map<String, Object> doInBackground() throws Exception {
                apiClient = new BackendApiClient(url, "");
                Map<String, Object> login = apiClient.login(email, pwd);
                apiClient.registerDevice(config.getDeviceIdentifier(), config.getDeviceName(), System.getProperty("os.name"));
                List<Map<String, Object>> orgs = apiClient.fetchOrganizations();
                Map<String, Object> combined = new HashMap<>(login);
                combined.put("orgs", orgs);
                return combined;
            }

            @Override
            protected void done() {
                loginButton.setEnabled(true);
                try {
                    Map<String, Object> result = get();
                    String token = (String) result.get("token");
                    config.setServerUrl(url);
                    config.setAuthToken(token);
                    config.save();

                    authStatusLabel.setText("✓ " + result.get("fullName"));
                    authStatusLabel.setForeground(new Color(16, 185, 129));

                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> orgs = (List<Map<String, Object>>) result.get("orgs");
                    Long activeOrgId = (Long) result.get("activeOrgId");

                    suppressOrgEvents = true;
                    orgComboBox.removeAllItems();
                    OrgItem initialSelected = null;
                    if (orgs != null) {
                        for (Map<String, Object> o : orgs) {
                            Long oid = ((Number) o.get("id")).longValue();
                            String oname = (String) o.get("name");
                            OrgItem item = new OrgItem(oid, oname);
                            orgComboBox.addItem(item);
                            if (activeOrgId != null && activeOrgId.equals(oid)) {
                                initialSelected = item;
                            }
                        }
                    }
                    if (initialSelected != null) {
                        orgComboBox.setSelectedItem(initialSelected);
                    }
                    suppressOrgEvents = false;

                    OrgItem chosen = (OrgItem) orgComboBox.getSelectedItem();
                    loadProjects(chosen != null ? chosen.id : activeOrgId);
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    authStatusLabel.setText("Login failed: " + cause.getMessage());
                    authStatusLabel.setForeground(new Color(239, 68, 68));
                }
            }
        };
        worker.execute();
    }

    private void loadProjects(Long orgId) {
        if (orgId == null || orgId == 0) {
            projectComboBox.removeAllItems();
            updateStartButtonState();
            return;
        }
        SwingWorker<List<Map<String, Object>>, Void> worker = new SwingWorker<>() {
            @Override
            protected List<Map<String, Object>> doInBackground() throws Exception {
                return apiClient.fetchProjects(orgId);
            }

            @Override
            protected void done() {
                try {
                    List<Map<String, Object>> projects = get();
                    projectComboBox.removeAllItems();
                    for (Map<String, Object> p : projects) {
                        String role = (String) p.get("currentUserRole");
                        if ("VIEWER".equalsIgnoreCase(role)) {
                            continue; // Read-only viewers cannot track/upload activity
                        }
                        Long id = ((Number) p.get("id")).longValue();
                        String name = (String) p.get("name");
                        String key = (String) p.get("keyIdentifier");
                        projectComboBox.addItem(new ProjectItem(id, name + " (" + key + ")"));
                    }
                } catch (Exception ignored) {}
                updateStartButtonState();
            }
        };
        worker.execute();
    }

    private void selectFolder() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("Select Project Folder to Monitor");

        int res = chooser.showOpenDialog(this);
        if (res == JFileChooser.APPROVE_OPTION) {
            File selected = chooser.getSelectedFile();
            dirPathField.setText(selected.getAbsolutePath());
            config.setMonitoredDirectory(selected.getAbsolutePath());
            config.save();
            updateStartButtonState();
        }
    }

    private void toggleTracking() {
        if (watcherService != null && watcherService.isRunning()) {
            watcherService.stop();
            watcherService = null;
            toggleWatchButton.setText("Start Tracking");
            toggleWatchButton.setBackground(new Color(16, 185, 129));
            statusBadge.setText("● STOPPED");
            statusBadge.setForeground(new Color(148, 163, 184));
            browseButton.setEnabled(true);
            orgComboBox.setEnabled(true);
            projectComboBox.setEnabled(true);
            consentCheckBox.setEnabled(true);
            updateStartButtonState();
        } else {
            if (!consentCheckBox.isSelected()) {
                JOptionPane.showMessageDialog(this, "Please check the folder monitoring consent box before starting.", "Consent Required", JOptionPane.WARNING_MESSAGE);
                return;
            }
            ProjectItem selectedProj = (ProjectItem) projectComboBox.getSelectedItem();
            if (selectedProj == null) {
                JOptionPane.showMessageDialog(this, "Please select a project you have write access to.", "Project Required", JOptionPane.WARNING_MESSAGE);
                return;
            }
            String pathStr = dirPathField.getText().trim();
            if (pathStr.isEmpty()) return;

            File folder = new File(pathStr);
            if (!folder.exists() || !folder.isDirectory()) {
                JOptionPane.showMessageDialog(this, "Selected path is not a valid directory.", "Error", JOptionPane.ERROR_MESSAGE);
                return;
            }

            config.setProjectId(selectedProj.id);
            config.save();

            try {
                watcherService = new FileSystemWatcherService(folder.toPath(), this::onFileEventDetected);
                watcherService.start();

                toggleWatchButton.setText("Stop Tracking");
                toggleWatchButton.setBackground(new Color(239, 68, 68));
                statusBadge.setText("● ACTIVE TRACKING");
                statusBadge.setForeground(new Color(16, 185, 129));
                browseButton.setEnabled(false);
                orgComboBox.setEnabled(false);
                projectComboBox.setEnabled(false);
                consentCheckBox.setEnabled(false);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Could not start watcher: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void onFileEventDetected(TrackedEvent event) {
        totalCaptured++;
        eventQueue.enqueue(event);
        pendingRowIds.put(event.getClientEventId(), event);

        SwingUtilities.invokeLater(() -> {
            statCapturedLabel.setText("Captured: " + totalCaptured);
            statQueuedLabel.setText("Queued Offline: " + eventQueue.size());

            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm:ss");
            String timeStr = fmt.format(event.getEventTimestamp().atZone(java.time.ZoneId.systemDefault()));
            String displayPath = event.getOldFilePath() != null
                    ? event.getOldFilePath() + " -> " + event.getFilePath()
                    : event.getFilePath();

            tableModel.insertRow(0, new Object[]{
                    timeStr,
                    event.getEventType(),
                    displayPath,
                    event.getFileSizeBytes() != null ? event.getFileSizeBytes() : "-",
                    "QUEUED"
            });
            rowEventIds.add(0, event.getClientEventId());

            if (tableModel.getRowCount() > 500) {
                int last = tableModel.getRowCount() - 1;
                tableModel.removeRow(last);
                if (last < rowEventIds.size()) {
                    String removedId = rowEventIds.remove(last);
                    pendingRowIds.remove(removedId);
                }
            }
        });
    }

    private void startPeriodicSync() {
        syncExecutor.scheduleWithFixedDelay(() -> {
            if (eventQueue.isEmpty()) return;
            if (apiClient.getAuthToken() == null || apiClient.getAuthToken().isBlank()) return;

            ProjectItem item = (ProjectItem) projectComboBox.getSelectedItem();
            Long selectedProjectId = item != null ? item.id : config.getProjectId();
            if (selectedProjectId == null || selectedProjectId <= 0) return;

            List<TrackedEvent> batch = eventQueue.pollBatch(50);
            if (batch.isEmpty()) return;

            boolean success = apiClient.uploadActivityBatch(selectedProjectId, config.getDeviceIdentifier(), batch);
            if (success) {
                totalUploaded += batch.size();
                Set<String> uploadedIds = new HashSet<>();
                for (TrackedEvent ev : batch) {
                    uploadedIds.add(ev.getClientEventId());
                    pendingRowIds.remove(ev.getClientEventId());
                }
                SwingUtilities.invokeLater(() -> {
                    statUploadedLabel.setText("Uploaded: " + totalUploaded);
                    statQueuedLabel.setText("Queued Offline: " + eventQueue.size());

                    for (int i = 0; i < rowEventIds.size() && i < tableModel.getRowCount(); i++) {
                        if (uploadedIds.contains(rowEventIds.get(i))) {
                            tableModel.setValueAt("✓ UPLOADED", i, 4);
                        }
                    }
                });
            } else {
                eventQueue.requeueFront(batch);
                SwingUtilities.invokeLater(() -> {
                    statQueuedLabel.setText("Queued Offline: " + eventQueue.size());
                });
            }
        }, 3, 3, TimeUnit.SECONDS);
    }

    private static class OrgItem {
        final Long id;
        final String label;

        OrgItem(Long id, String label) {
            this.id = id;
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static class ProjectItem {
        final Long id;
        final String label;

        ProjectItem(Long id, String label) {
            this.id = id;
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }
}
