package com.robomower.bluetooth;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;

public class MainActivity extends Activity {
    private static final int REQ_BT = 41;
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private BluetoothAdapter adapter;
    private BluetoothSocket socket;
    private OutputStream out;
    private InputStream in;
    private Thread reader;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Spinner devices;
    private TextView status, log;
    private EditText message;
    private Button connectBtn, sendBtn, disconnectBtn;
    private final ArrayList<BluetoothDevice> paired = new ArrayList<>();

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        adapter = BluetoothAdapter.getDefaultAdapter();
        buildUi();
        if (adapter == null) { setStatus("Is phone mein Bluetooth supported nahi hai"); return; }
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_BT);
        } else loadPaired();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this); root.setOrientation(1); root.setPadding(22,22,22,22); root.setBackgroundColor(Color.rgb(12,18,29));
        TextView title = new TextView(this); title.setText("ROBO MOWER\nBLUETOOTH TERMINAL"); title.setTextColor(Color.WHITE); title.setTextSize(23); title.setGravity(Gravity.CENTER); title.setPadding(0,12,0,18); root.addView(title);
        status = new TextView(this); status.setText("● DISCONNECTED"); status.setTextColor(Color.rgb(255,190,70)); status.setTextSize(16); status.setGravity(Gravity.CENTER); status.setPadding(0,8,0,16); root.addView(status);
        devices = new Spinner(this); root.addView(devices);
        LinearLayout row = new LinearLayout(this); row.setOrientation(0);
        connectBtn = makeButton("CONNECT"); disconnectBtn = makeButton("DISCONNECT"); row.addView(connectBtn,new LinearLayout.LayoutParams(0,54,1)); row.addView(disconnectBtn,new LinearLayout.LayoutParams(0,54,1)); root.addView(row);
        TextView label = new TextView(this); label.setText("RECEIVED DATA"); label.setTextColor(Color.LTGRAY); label.setPadding(0,16,0,6); root.addView(label);
        ScrollView scroll = new ScrollView(this); log = new TextView(this); log.setTextColor(Color.rgb(120,235,170)); log.setTextSize(14); log.setTextIsSelectable(true); log.setPadding(12,12,12,12); log.setBackgroundColor(Color.rgb(24,32,44)); scroll.addView(log); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        message = new EditText(this); message.setSingleLine(false); message.setTextColor(Color.WHITE); message.setHintTextColor(Color.GRAY); message.setHint("Type a character or message..."); root.addView(message);
        sendBtn = makeButton("SEND TO ARDUINO"); root.addView(sendBtn,new LinearLayout.LayoutParams(-1,54));
        TextView note = new TextView(this); note.setText("SPP • 9600 baud on Arduino • Pair module in phone Bluetooth settings first"); note.setTextColor(Color.GRAY); note.setTextSize(11); note.setGravity(Gravity.CENTER); note.setPadding(0,12,0,0); root.addView(note);
        setContentView(root);
        connectBtn.setOnClickListener(v -> connectSelected());
        disconnectBtn.setOnClickListener(v -> disconnect());
        sendBtn.setOnClickListener(v -> sendText());
    }
    private Button makeButton(String s) { Button b = new Button(this); b.setText(s); b.setTextColor(Color.WHITE); b.setTextSize(13); b.setAllCaps(false); return b; }
    private void setStatus(String s) { status.setText(s); }
    private void loadPaired() {
        try {
            if (!adapter.isEnabled()) { setStatus("Phone Bluetooth OFF — turn it ON"); return; }
            paired.clear(); ArrayList<String> names = new ArrayList<>(); Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            for (BluetoothDevice d : bonded) { paired.add(d); String n = d.getName(); names.add((n == null ? "Bluetooth device" : n) + "  •  " + d.getAddress()); }
            if (names.isEmpty()) names.add("No paired devices — pair JDY module in Settings");
            devices.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
            setStatus("● READY — select paired JDY module");
        } catch (SecurityException e) { setStatus("Bluetooth permission required"); }
    }
    private void connectSelected() {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_BT); return; }
        if (paired.isEmpty() || devices.getSelectedItemPosition() >= paired.size()) { setStatus("Pair JDY module in phone Settings first"); return; }
        final BluetoothDevice d = paired.get(devices.getSelectedItemPosition());
        setStatus("Connecting...");
        new Thread(() -> {
            try {
                adapter.cancelDiscovery(); BluetoothSocket s = d.createRfcommSocketToServiceRecord(SPP_UUID); s.connect();
                socket = s; out = s.getOutputStream(); in = s.getInputStream();
                main.post(() -> setStatus("● CONNECTED — " + safeName(d)));
                startReader();
            } catch (Exception e) { main.post(() -> setStatus("Connection failed: " + e.getMessage())); closeSocket(); }
        }).start();
    }
    private String safeName(BluetoothDevice d) { try { return d.getName(); } catch (Exception e) { return "JDY device"; } }
    private void startReader() {
        reader = new Thread(() -> { byte[] buf = new byte[256]; try { int n; while (in != null && (n = in.read(buf)) != -1) { String got = new String(buf,0,n,StandardCharsets.UTF_8); main.post(() -> log.append(got)); } } catch (Exception ignored) {} }); reader.start();
    }
    private void sendText() {
        String s = message.getText().toString(); if (s.isEmpty()) return;
        try { if (out == null) { setStatus("Connect Bluetooth first"); return; } out.write(s.getBytes(StandardCharsets.UTF_8)); out.flush(); log.append("\n> " + s); message.setText(""); }
        catch (Exception e) { setStatus("Send failed: " + e.getMessage()); }
    }
    private void disconnect() { closeSocket(); setStatus("● DISCONNECTED"); }
    private void closeSocket() { try { if (socket != null) socket.close(); } catch (Exception ignored) {} socket=null; in=null; out=null; }
    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) { super.onRequestPermissionsResult(r,p,g); if (r==REQ_BT) { if (g.length>0 && g[0]==PackageManager.PERMISSION_GRANTED) loadPaired(); else setStatus("Bluetooth permission denied"); } }
    @Override protected void onDestroy() { disconnect(); super.onDestroy(); }
}
