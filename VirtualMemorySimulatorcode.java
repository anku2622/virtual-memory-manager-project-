import javax.swing.*;
import javax.swing.border.TitledBorder;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.event.*;
import java.util.*;
import java.util.List;

public class VirtualMemorySimulator extends JFrame {

    // --- Core Constants ---
    private static final int DEFAULT_NUM_FRAMES = 6;
    private static final int DEFAULT_PAGES_PER_PROCESS = 8;
    private enum Policy { FIFO, LRU, OPT, RND } // Page Replacement Policies
    private Policy currentPolicy = Policy.FIFO; // Default policy for selection UI
    private final String CARD_SETTINGS = "SETTINGS_PAGE";
    private final String CARD_SIMULATION = "SIMULATION_PAGE";
    private final String CARD_HISTORY = "HISTORY_PAGE";

    // --- Simulation State ---
    private PhysicalMemory physicalMemory;
    private SwapArea swapArea;
    private Map<Integer, ProcessControlBlock> processes = new LinkedHashMap<>();
    private int nextPid = 1;
    private long memoryAccesses = 0;
    private long pageFaults = 0;
    private final Random globalRandom = new Random();
    
    // CRITICAL FLAG for conditional policy selection
    private boolean isMemoryFullAndFaultOccurred = false; 

    // --- GUI Components (Scoped for CardLayout) ---
    private JPanel cardPanel;
    private CardLayout cardLayout;
    
    // Page 1: Settings
    private JSpinner framesSpinner, pagesSpinner;
    
    // Page 2: Simulation Console
    private FramesTableModel framesTableModel;
    private JTable framesTable;
    private DefaultListModel<String> swapListModel;
    private JTextArea pcbArea;
    private JComboBox<String> procSelect;
    private JSpinner pageSpinner;
    private JComboBox<String> policyCombo;
    private JLabel lblPolicyStatus;
    
    // Page 3: History & Stats
    private JTextArea logArea;
    private JLabel lblAccesses, lblFaults, lblRate;

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception e) {
            // Use default L&F if system L&F fails
        }
        SwingUtilities.invokeLater(() -> {
            VirtualMemorySimulator sim = new VirtualMemorySimulator();
            sim.setVisible(true);
        });
    }

    public VirtualMemorySimulator() {
        setTitle("🧠 Virtual Memory Manager Simulator");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1200, 750);
        setLocationRelativeTo(null);
        
        initSimulation(DEFAULT_NUM_FRAMES, DEFAULT_PAGES_PER_PROCESS);
        initGUI();
    }
    
    // --- Simulation Setup ---
    
    private void initSimulation(int numFrames, int pagesPerProcess) {
        physicalMemory = new PhysicalMemory(numFrames);
        swapArea = new SwapArea();
        processes.clear();
        nextPid = 1;
        memoryAccesses = 0;
        pageFaults = 0;
        isMemoryFullAndFaultOccurred = false; // Reset conditional flag
        
        if (logArea != null) logArea.setText("");
        
        // Disable policy combo until memory is full
        if (policyCombo != null) {
            policyCombo.setEnabled(false);
            policyCombo.setSelectedIndex(0);
            currentPolicy = Policy.FIFO;
        }
        if (lblPolicyStatus != null) lblPolicyStatus.setText("Status: Memory not full. Replacement policy disabled.");
        
        // Ensure at least one process exists on start
        createProcess(pagesPerProcess); 
    }
    
    private void createProcess(int numPages) {
        if (processes.size() >= 6) {
            JOptionPane.showMessageDialog(this, "Reached max processes (6).", "Info", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        ProcessControlBlock pcb = new ProcessControlBlock(nextPid++, numPages);
        processes.put(pcb.pid, pcb);
    }
    

    // --- CardLayout GUI Setup ---
    
    private void initGUI() {
        cardLayout = new CardLayout();
        cardPanel = new JPanel(cardLayout);

        // 1. Settings Page
        cardPanel.add(createSettingsPanel(), CARD_SETTINGS);
        // 2. Simulation Page
        cardPanel.add(createSimulationPanel(), CARD_SIMULATION);
        // 3. History Page
        cardPanel.add(createHistoryPanel(), CARD_HISTORY);

        getContentPane().add(cardPanel, BorderLayout.CENTER);
        
        // Initial view
        cardLayout.show(cardPanel, CARD_SETTINGS);
        
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowActivated(WindowEvent e) {
                if (procSelect != null) updateProcSelect(procSelect);
                refreshAll();
            }
        });
    }
    
    private JPanel createSettingsPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(new Color(240, 248, 255)); // Alice Blue background
        
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(15, 15, 15, 15);
        gbc.anchor = GridBagConstraints.CENTER;
        
        // --- Header ---
        JLabel title = new JLabel("Virtual Memory Simulator Setup");
        title.setFont(new Font("Arial", Font.BOLD, 36));
        title.setForeground(new Color(41, 128, 185)); // Deep Blue
        gbc.gridx = 0; gbc.gridy = 0; gbc.gridwidth = 2;
        panel.add(title, gbc);
        
        JLabel subtitle = new JLabel("Define memory size and process parameters to begin.", SwingConstants.CENTER);
        subtitle.setFont(new Font("Arial", Font.ITALIC, 16));
        gbc.gridy = 1;
        panel.add(subtitle, gbc);
        
        // --- Input Panel ---
        JPanel inputPanel = new JPanel(new GridLayout(2, 2, 20, 20));
        inputPanel.setBorder(BorderFactory.createEmptyBorder(20, 50, 20, 50));
        
        // Frames Setting
        JLabel lblFrames = new JLabel("Physical Frames (M):");
        lblFrames.setFont(new Font("Arial", Font.PLAIN, 18));
        framesSpinner = new JSpinner(new SpinnerNumberModel(DEFAULT_NUM_FRAMES, 1, 32, 1));
        framesSpinner.setPreferredSize(new Dimension(80, 35));
        
        // Pages Setting
        JLabel lblPages = new JLabel("Pages per Process (N):");
        lblPages.setFont(new Font("Arial", Font.PLAIN, 18));
        pagesSpinner = new JSpinner(new SpinnerNumberModel(DEFAULT_PAGES_PER_PROCESS, 2, 64, 1));
        pagesSpinner.setPreferredSize(new Dimension(80, 35));

        inputPanel.add(lblFrames);
        inputPanel.add(framesSpinner);
        inputPanel.add(lblPages);
        inputPanel.add(pagesSpinner);
        
        gbc.gridy = 2; gbc.gridwidth = 2; gbc.fill = GridBagConstraints.HORIZONTAL;
        panel.add(inputPanel, gbc);

        // --- Start Button ---
        JButton btnStart = new JButton("🚀 Start Simulation");
        btnStart.setFont(new Font("Arial", Font.BOLD, 22));
        btnStart.setBackground(new Color(46, 204, 113)); // Emerald Green
        btnStart.setForeground(Color.WHITE);
        btnStart.setOpaque(true);
        btnStart.setBorderPainted(false);
        btnStart.setPreferredSize(new Dimension(300, 60));
        
        btnStart.addActionListener(e -> {
            int frames = (int) framesSpinner.getValue();
            int pages = (int) pagesSpinner.getValue();
            initSimulation(frames, pages);
            updateProcSelect(procSelect);
            cardLayout.show(cardPanel, CARD_SIMULATION);
        });
        gbc.gridy = 3; gbc.insets = new Insets(40, 15, 15, 15);
        panel.add(btnStart, gbc);
        
        return panel;
    }

    private JPanel createSimulationPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        
        // --- Top Navigation/Control Bar (Styled Header) ---
        JPanel topNav = new JPanel(new BorderLayout());
        topNav.setBackground(new Color(52, 152, 219)); // Primary Blue
        topNav.setBorder(BorderFactory.createEmptyBorder(10, 15, 10, 15));
        
        JPanel navLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 15, 0));
        navLeft.setOpaque(false);
        
        JButton btnBack = new JButton("◀ Settings");
        btnBack.addActionListener(e -> cardLayout.show(cardPanel, CARD_SETTINGS));
        navLeft.add(btnBack);
        
        JButton btnNewProc = new JButton("➕ New Process");
        btnNewProc.addActionListener(e -> {
            createProcess((int) pagesSpinner.getValue()); // Use configured pages
            updateProcSelect(procSelect);
            refreshAll();
        });
        navLeft.add(btnNewProc);
        
        topNav.add(navLeft, BorderLayout.WEST);
        
        JPanel navRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 15, 0));
        navRight.setOpaque(false);
        
        JButton btnViewHistory = new JButton("📖 View History");
        btnViewHistory.addActionListener(e -> {
            refreshStats();
            cardLayout.show(cardPanel, CARD_HISTORY);
        });
        navRight.add(btnViewHistory);
        
        topNav.add(navRight, BorderLayout.EAST);
        panel.add(topNav, BorderLayout.NORTH);
        
        // --- Main Content Split ---
        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        mainSplit.setResizeWeight(0.65);
        
        // --- Left Side: Memory & Page Table Visualization ---
        JPanel leftPanel = new JPanel(new BorderLayout(10, 10));
        leftPanel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 5));

        // Physical Frames Table
        framesTableModel = new FramesTableModel();
        framesTable = new JTable(framesTableModel);
        framesTable.setRowHeight(30);
        JScrollPane framesScroll = new JScrollPane(framesTable);
        framesScroll.setBorder(createStyledBorder("Physical Frames (M)", new Color(0, 100, 0)));
        
        // Swap Area List
        swapListModel = new DefaultListModel<>();
        JList<String> swapList = new JList<>(swapListModel);
        swapList.setBackground(new Color(255, 240, 245));
        JScrollPane swapScroll = new JScrollPane(swapList);
        swapScroll.setPreferredSize(new Dimension(0, 120));
        swapScroll.setBorder(createStyledBorder("Swap Area", Color.GRAY));

        // PCB Area
        pcbArea = new JTextArea(10, 20);
        pcbArea.setEditable(false);
        pcbArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane pcbScroll = new JScrollPane(pcbArea);
        pcbScroll.setPreferredSize(new Dimension(0, 200));
        pcbScroll.setBorder(createStyledBorder("Process Page Tables", Color.DARK_GRAY));
        
        JSplitPane vizSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, framesScroll, swapScroll);
        vizSplit.setResizeWeight(0.7);

        leftPanel.add(vizSplit, BorderLayout.CENTER);
        leftPanel.add(pcbScroll, BorderLayout.SOUTH);
        
        mainSplit.setLeftComponent(leftPanel);
        
        // --- Right Side: Access Controls & Policy Selection ---
        JPanel rightPanel = new JPanel(new BorderLayout(10, 10));
        rightPanel.setBorder(BorderFactory.createEmptyBorder(10, 5, 10, 10));

        // Policy Control Panel
        JPanel policyControl = new JPanel(new BorderLayout(10, 10));
        policyControl.setBorder(createStyledBorder("Replacement Algorithm Selection", new Color(192, 57, 43))); // Red
        
        // The policy combo box
        policyCombo = new JComboBox<>(new String[]{"FIFO", "LRU", "Optimal (OPT)", "Random (RND)"});
        policyCombo.addActionListener(e -> {
            String s = (String) policyCombo.getSelectedItem();
            if ("LRU".equals(s)) currentPolicy = Policy.LRU;
            else if ("Optimal (OPT)".equals(s)) currentPolicy = Policy.OPT;
            else if ("Random (RND)".equals(s)) currentPolicy = Policy.RND;
            else currentPolicy = Policy.FIFO;
            lblPolicyStatus.setText("Status: Policy set to **" + currentPolicy.toString() + "**.");
        });
        
        lblPolicyStatus = new JLabel("Status: Memory not full. Replacement policy disabled.", SwingConstants.CENTER);
        lblPolicyStatus.setForeground(new Color(192, 57, 43));
        lblPolicyStatus.setFont(new Font("Arial", Font.BOLD, 12));
        
        policyControl.add(lblPolicyStatus, BorderLayout.NORTH);
        policyControl.add(policyCombo, BorderLayout.CENTER);
        // Initially disable policy selection until memory is full (done in initSimulation)
        
        // Access controls
        JPanel accPanel = new JPanel();
        accPanel.setLayout(new BoxLayout(accPanel, BoxLayout.Y_AXIS));
        accPanel.setBorder(createStyledBorder("Memory Access Controls", new Color(138, 43, 226))); // Purple

        // Input Row
        JPanel inputRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 5, 5));
        procSelect = new JComboBox<>();
        procSelect.setPreferredSize(new Dimension(100, 30));
        procSelect.addActionListener(e -> {
            String s = (String) procSelect.getSelectedItem();
            if (s != null && processes.containsKey(Integer.parseInt(s.split(" ")[1]))) {
                int pid = Integer.parseInt(s.split(" ")[1]);
                ProcessControlBlock pcb = processes.get(pid);
                pageSpinner.setModel(new SpinnerNumberModel(0, 0, Math.max(0, pcb.numPages - 1), 1));
            }
        });

        pageSpinner = new JSpinner(new SpinnerNumberModel(0, 0, 0, 1));
        pageSpinner.setPreferredSize(new Dimension(60, 30));

        inputRow.add(new JLabel("Process:"));
        inputRow.add(procSelect);
        inputRow.add(new JLabel("Page #:"));
        inputRow.add(pageSpinner);
        
        // Button Row
        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 5, 5));
        
        JButton btnAccess = new JButton("Hit Page");
        btnAccess.setBackground(new Color(255, 165, 0));
        btnAccess.addActionListener(e -> {
            String psel = (String) procSelect.getSelectedItem();
            if (psel == null) return;
            int pid = Integer.parseInt(psel.split(" ")[1]);
            int page = (int) pageSpinner.getValue();
            memoryAccess(pid, page);
            refreshAll();
        });

        JButton btnRandom = new JButton("Random Access");
        btnRandom.addActionListener(e -> {
            List<Integer> pids = new ArrayList<>(processes.keySet());
            if (pids.isEmpty()) return;
            int pid = pids.get(globalRandom.nextInt(pids.size()));
            ProcessControlBlock pcb = processes.get(pid);
            int page = globalRandom.nextInt(pcb.numPages);
            memoryAccess(pid, page);
            refreshAll();
        });
        
        JButton btnRunSeq = new JButton("Run Sequence (10)");
        btnRunSeq.addActionListener(e -> {
            List<Integer> pids = new ArrayList<>(processes.keySet());
            if (pids.isEmpty()) return;
            for (int i = 0; i < 10; i++) {
                int pid = pids.get(globalRandom.nextInt(pids.size()));
                ProcessControlBlock pcb = processes.get(pid);
                int page = globalRandom.nextInt(pcb.numPages);
                memoryAccess(pid, page);
            }
            refreshAll();
        });

        btnRow.add(btnAccess);
        btnRow.add(btnRandom);
        btnRow.add(btnRunSeq);
        
        accPanel.add(inputRow);
        accPanel.add(btnRow);
        
        rightPanel.add(policyControl, BorderLayout.NORTH);
        rightPanel.add(accPanel, BorderLayout.CENTER);
        
        mainSplit.setRightComponent(rightPanel);
        panel.add(mainSplit, BorderLayout.CENTER);
        
        return panel;
    }
    
    private JPanel createHistoryPanel() {
        JPanel panel = new JPanel(new BorderLayout(10, 10));
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        
        // --- Top Navigation/Control Bar (Styled Header) ---
        JPanel topNav = new JPanel(new FlowLayout(FlowLayout.LEFT, 15, 8));
        topNav.setBackground(new Color(52, 152, 219));
        
        JButton btnBack = new JButton("◀ Back to Simulation");
        btnBack.addActionListener(e -> cardLayout.show(cardPanel, CARD_SIMULATION));
        topNav.add(btnBack);
        
        JButton btnClearLog = new JButton("🧹 Clear All & Reset");
        btnClearLog.addActionListener(e -> {
            initSimulation(DEFAULT_NUM_FRAMES, DEFAULT_PAGES_PER_PROCESS);
            framesSpinner.setValue(DEFAULT_NUM_FRAMES);
            pagesSpinner.setValue(DEFAULT_PAGES_PER_PROCESS);
            updateProcSelect(procSelect);
            refreshAll();
            cardLayout.show(cardPanel, CARD_SETTINGS);
        });
        topNav.add(btnClearLog);
        
        panel.add(topNav, BorderLayout.NORTH);

        // --- Stats Area ---
        JPanel statsPanel = new JPanel(new GridLayout(1, 3, 20, 0));
        statsPanel.setBorder(createStyledBorder("CUMULATIVE STATISTICS", new Color(192, 57, 43)));
        
        lblAccesses = new JLabel("Memory Accesses: 0", JLabel.CENTER);
        lblFaults = new JLabel("Page Faults: 0", JLabel.CENTER);
        lblRate = new JLabel("Fault Rate: 0.00%", JLabel.CENTER);
        
        lblAccesses.setFont(new Font("Arial", Font.BOLD, 16));
        lblFaults.setFont(new Font("Arial", Font.BOLD, 16));
        lblRate.setFont(new Font("Arial", Font.BOLD, 16));
        
        statsPanel.add(lblAccesses);
        statsPanel.add(lblFaults);
        statsPanel.add(lblRate);
        
        panel.add(statsPanel, BorderLayout.SOUTH);

        // --- History Log ---
        logArea = new JTextArea();
        logArea.setEditable(false);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(createStyledBorder("Detailed Access History (Log)", Color.BLACK));
        
        panel.add(logScroll, BorderLayout.CENTER);
        
        return panel;
    }
    
    // Helper method for styled borders
    private TitledBorder createStyledBorder(String title, Color color) {
        TitledBorder border = BorderFactory.createTitledBorder(
            BorderFactory.createLineBorder(color, 2), title, 
            TitledBorder.CENTER, TitledBorder.TOP, 
            new Font("Arial", Font.BOLD, 14), color
        );
        return border;
    }

    // --- Simulation Logic (Conditional Policy) ---
    
    private void memoryAccess(int pid, int pageNumber) {
        memoryAccesses++;
        ProcessControlBlock pcb = processes.get(pid);
        if (pcb == null) return;
        
        Integer frameIndex = pcb.pageTable.get(pageNumber);
        String logEntry;

        if (frameIndex != null && frameIndex >= 0) {
            // Hit
            physicalMemory.touchFrame(frameIndex);
            logEntry = String.format("Access #%d: PID %d, Page %d -> ✅ HIT (Frame %d)", 
                memoryAccesses, pid, pageNumber, frameIndex);
        } else {
            // Page fault
            pageFaults++;
            
            // --- CRITICAL CONDITIONAL LOGIC FOR POLICY SELECTION ---
            boolean wasReplacementNeeded = physicalMemory.findFreeFrame() < 0;
            
            // Check if this is the first time a fault occurred when memory is full
            if (wasReplacementNeeded && !isMemoryFullAndFaultOccurred) {
                isMemoryFullAndFaultOccurred = true;
                policyCombo.setEnabled(true); // Enable selection!
                lblPolicyStatus.setText("Status:⚠️ MEMORY FULL! Choose a replacement policy to continue.");
                logAccess("--- MEMORY FULL! Replacement policies ENABLED. ---");
            }
            
            int targetFrameIndex = handlePageFault(pcb, pageNumber, wasReplacementNeeded);
            String policyUsed = wasReplacementNeeded ? currentPolicy.toString() : "N/A (Free Frame)";
            
            logEntry = String.format("Access #%d: PID %d, Page %d -> ❌ FAULT (Policy: %s, Loaded: F%d)",
                        memoryAccesses, pid, pageNumber, policyUsed, targetFrameIndex);
        }
        logAccess(logEntry);
    }
    
    private int handlePageFault(ProcessControlBlock pcb, int pageNumber, boolean replacementNeeded) {
        int targetFrame;

        if (!replacementNeeded) {
            targetFrame = physicalMemory.findFreeFrame();
        } else {
            // Memory is full, select victim based on chosen policy
            int victim = selectVictimFrame();
            targetFrame = victim;
            
            Frame old = physicalMemory.frames[victim];
            if (old != null && !old.isFree()) {
                ProcessControlBlock victimPcb = processes.get(old.pid);
                if (victimPcb != null) {
                    // Update victim's page table: it is now swapped out (-1 means not in memory)
                    victimPcb.pageTable.put(old.pageNumber, -1);
                    victimPcb.pagesInMemory.remove((Integer) old.pageNumber);
                    swapArea.swapOut(old.pid, old.pageNumber);
                    logAccess(String.format(">> SWAPPED OUT: P%d Page %d (Victim Frame F%d)", old.pid, old.pageNumber, victim));
                }
            }
        }
        
        // Load the new page into the target frame
        physicalMemory.loadIntoFrame(targetFrame, pcb.pid, pageNumber);
        pcb.pageTable.put(pageNumber, targetFrame);
        pcb.pagesInMemory.add(pageNumber);
        return targetFrame;
    }

    private int selectVictimFrame() {
        if (currentPolicy == Policy.FIFO) return physicalMemory.selectVictimFIFO();
        if (currentPolicy == Policy.LRU) return physicalMemory.selectVictimLRU();
        
        // OPTIMAL (OPT) Policy: Since we don't have a future reference string, 
        // we'll use a Random selection and log a note about the approximation.
        if (currentPolicy == Policy.OPT) {
             logAccess("!! OPTIMAL Policy Selected: Approximating by choosing RANDOM victim as future is unknown.");
            return physicalMemory.selectVictimRandom(globalRandom);
        }
        
        if (currentPolicy == Policy.RND) return physicalMemory.selectVictimRandom(globalRandom);
        
        // Default to FIFO if something goes wrong
        return physicalMemory.selectVictimFIFO();
    }
    
    // --- GUI Refresh Helpers ---
    
    private void logAccess(String message) {
        if (logArea != null) {
            logArea.append(message + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        }
    }

    private void refreshStats() {
        lblAccesses.setText("Memory Accesses: " + memoryAccesses);
        lblFaults.setText("Page Faults: " + pageFaults);
        double rate = memoryAccesses == 0 ? 0.0 : (100.0 * pageFaults / memoryAccesses);
        lblRate.setText(String.format("Fault Rate: %.2f%%", rate));
    }
    
    private void refreshAll() {
        if (framesTableModel != null) framesTableModel.fireTableDataChanged();
        
        if (swapListModel != null) {
            swapListModel.clear();
            for (String s : swapArea.listSwapped()) swapListModel.addElement(s);
        }
        
        if (pcbArea != null) {
            StringBuilder sb = new StringBuilder();
            for (ProcessControlBlock pcb : processes.values()) {
                sb.append(pcb).append("\n");
            }
            pcbArea.setText(sb.toString());
        }
        refreshStats();
    }

    private void updateProcSelect(JComboBox<String> sel) {
        sel.removeAllItems();
        for (Integer pid : processes.keySet()) {
            sel.addItem("PID " + pid);
        }
        if (sel.getItemCount() > 0) sel.setSelectedIndex(0);
    }
    
    // --- Inner Classes ---
    
    private static class ProcessControlBlock {
        final int pid;
        final int numPages;
        final Map<Integer, Integer> pageTable; // Key: Page #, Value: Frame # (-1 if swapped)
        final Set<Integer> pagesInMemory; // Quick check for pages in memory

        ProcessControlBlock(int pid, int numPages) {
            this.pid = pid;
            this.numPages = numPages;
            this.pageTable = new HashMap<>();
            this.pagesInMemory = new HashSet<>();
            for (int i = 0; i < numPages; i++) pageTable.put(i, -1);
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            sb.append("PID ").append(pid).append(" (pages=").append(numPages).append(")\n");
            sb.append(" In-memory: ").append(pagesInMemory.size()).append("/").append(numPages).append("\n");
            sb.append(" Page Table (page->frame):\n");
            for (int i = 0; i < numPages; i++) {
                Integer f = pageTable.get(i);
                String frameStatus = (f == null || f < 0) ? "SWAPPED" : "F" + f;
                sb.append(String.format(" p%-2d -> %s\n", i, frameStatus));
            }
            return sb.toString();
        }
    }

    private static class Frame {
        int index;
        int pid;
        int pageNumber;
        long loadedAt; // For FIFO
        long lastAccess; // For LRU
        
        Frame(int index) {
            this.index = index;
            this.pid = -1;
            this.pageNumber = -1;
            this.loadedAt = 0;
            this.lastAccess = 0;
        }
        boolean isFree() { return pid == -1; }
    }

    private class PhysicalMemory {
        Frame[] frames;
        private long timeCounter = 0; // Global time counter for access/load timestamps

        PhysicalMemory(int numFrames) {
            frames = new Frame[numFrames];
            for (int i = 0; i < numFrames; i++) frames[i] = new Frame(i);
        }

        int findFreeFrame() {
            for (Frame f : frames) if (f.isFree()) return f.index;
            return -1;
        }

        void loadIntoFrame(int index, int pid, int pageNumber) {
            Frame f = frames[index];
            f.pid = pid;
            f.pageNumber = pageNumber;
            f.loadedAt = ++timeCounter;
            f.lastAccess = f.loadedAt;
        }

        void touchFrame(int index) {
            frames[index].lastAccess = ++timeCounter;
        }

        int selectVictimFIFO() {
            long min = Long.MAX_VALUE;
            int sel = -1;
            for (Frame f : frames) {
                if (!f.isFree() && f.loadedAt < min) {
                    min = f.loadedAt;
                    sel = f.index;
                }
            }
            return sel;
        }

        int selectVictimLRU() {
            long min = Long.MAX_VALUE;
            int sel = -1;
            for (Frame f : frames) {
                if (!f.isFree() && f.lastAccess < min) {
                    min = f.lastAccess;
                    sel = f.index;
                }
            }
            return sel;
        }
        
        int selectVictimRandom(Random random) {
            List<Integer> occupiedFrames = new ArrayList<>();
            for (Frame f : frames) {
                if (!f.isFree()) occupiedFrames.add(f.index);
            }
            if (!occupiedFrames.isEmpty()) {
                return occupiedFrames.get(random.nextInt(occupiedFrames.size()));
            }
            return -1;
        }
    }

    private class SwapArea {
        private final LinkedList<String> swapped = new LinkedList<>();

        void swapOut(int pid, int pageNumber) {
            String key = "P" + pid + ":p" + pageNumber;
            swapped.add(key);
        }

        List<String> listSwapped() {
            return Collections.unmodifiableList(swapped);
        }
    }

    private class FramesTableModel extends AbstractTableModel {
        private final String[] cols = {"Frame#", "PID", "Page", "LoadedAt (FIFO)", "LastAccess (LRU)"};

        @Override
        public int getRowCount() { return physicalMemory.frames.length; }
        @Override
        public int getColumnCount() { return cols.length; }
        @Override
        public String getColumnName(int column) { return cols[column]; }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            Frame f = physicalMemory.frames[rowIndex];
            switch (columnIndex) {
                case 0: return "F" + rowIndex;
                case 1: return f.isFree() ? "-" : f.pid;
                case 2: return f.isFree() ? "-" : f.pageNumber;
                case 3: return f.isFree() ? "-" : f.loadedAt;
                case 4: return f.isFree() ? "-" : f.lastAccess;
            }
            return "";
        }
    }
}