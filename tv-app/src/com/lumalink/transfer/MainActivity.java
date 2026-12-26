package com.lumalink.transfer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.lumalink.transfer.core.StoredFile;

import java.io.File;
import java.util.List;

/**
 * 电视 / 手机主界面：左边展示二维码 + 地址 + 连接码；右边是收到的文件列表。
 * 全部操作可只用遥控器完成：方向键移动、确定键打开/安装、菜单键删除。
 */
public final class MainActivity extends Activity implements AppServer.Listener {
    private static final int REQ_STORAGE = 1001;
    private static boolean sAskedStorage = false;

    private QrView qr;
    private TextView urlText;
    private TextView codeText;
    private TextView tipText;
    private TextView countText;
    private TextView emptyText;
    private TextView savePathText;
    private TextView deviceNameText;
    private ListView listView;
    private FileListAdapter adapter;
    private AppServer server;
    private final Handler netHandler = new Handler(Looper.getMainLooper());
    /** 前台期间每 2 秒复查一次局域网地址：开机后 Wi-Fi 晚连上、DHCP 换 IP 时界面都能自动更新出二维码。 */
    private final Runnable netPoll = new Runnable() {
        public void run() {
            if (server != null) server.refreshNetwork();
            netHandler.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Configuration cfg = getResources().getConfiguration();
        if ((cfg.uiMode & Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }
        setContentView(R.layout.activity_main);

        qr = (QrView) findViewById(R.id.qr);
        urlText = (TextView) findViewById(R.id.urlText);
        codeText = (TextView) findViewById(R.id.codeText);
        tipText = (TextView) findViewById(R.id.tipText);
        countText = (TextView) findViewById(R.id.countText);
        emptyText = (TextView) findViewById(R.id.emptyText);
        savePathText = (TextView) findViewById(R.id.savePathText);
        deviceNameText = (TextView) findViewById(R.id.deviceNameText);
        listView = (ListView) findViewById(R.id.listView);

        adapter = new FileListAdapter(this);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                StoredFile f = adapter.getItem(position);
                if (f != null) FileOpener.open(MainActivity.this, f);
            }
        });
        listView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                StoredFile f = adapter.getItem(position);
                if (f != null) confirmDelete(f);
                return true;
            }
        });

        server = AppServer.get(this);
        askStoragePermissionIfNeeded();
    }

    private void askStoragePermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 23 && !sAskedStorage && !server.isUsingPublicDir()) {
            if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                sAskedStorage = true;
                requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == REQ_STORAGE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                server = AppServer.restart(this);
                server.refreshNetwork();
                refreshUi();
            } else {
                Toast.makeText(this, "未授权存储：文件将保存在应用专属目录，网页互传不受影响", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        server = AppServer.get(this);
        server.addListener(this);
        server.refreshNetwork();
        refreshUi();
        listView.requestFocus();
        netHandler.removeCallbacks(netPoll);
        netHandler.postDelayed(netPoll, 2000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        netHandler.removeCallbacks(netPoll);
        if (server != null) server.removeListener(this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        netHandler.removeCallbacks(netPoll);
        if (isFinishing()) AppServer.stopInstance();
    }

    @Override
    public void onServerChanged() {
        refreshUi();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            int pos = listView.getSelectedItemPosition();
            if (pos == ListView.INVALID_POSITION || pos < 0 || pos >= adapter.getCount()) {
                if (adapter.getCount() == 0) {
                    Toast.makeText(this, "还没有文件可删除", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "请先用方向键选中文件", Toast.LENGTH_SHORT).show();
                }
            } else {
                confirmDelete(adapter.getItem(pos));
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void confirmDelete(final StoredFile f) {
        new AlertDialog.Builder(this)
                .setTitle("删除文件")
                .setMessage(f.name + "\n" + FileListAdapter.formatSize(f.size))
                .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        boolean ok = server.deleteFile(f.id);
                        Toast.makeText(MainActivity.this, ok ? "已删除" : "删除失败", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void refreshUi() {
        if (server == null) return;
        deviceNameText.setText(server.getDeviceName());
        File root = server.getRootPath();
        savePathText.setText("保存到：" + (root == null ? "-" : root.getAbsolutePath()));

        if (server.getPort() > 0 && server.getIp() != null) {
            String base = "http://" + server.getIp() + ":" + server.getPort();
            urlText.setText(base);
            codeText.setText("连接码  " + server.getToken());
            qr.setContent(base + "/?k=" + server.getToken());
            tipText.setText("手机 / 电脑扫码，或浏览器输入网址 + 连接码，无需安装 App");
        } else if (server.getPort() > 0) {
            urlText.setText("未连接局域网");
            codeText.setText("");
            qr.setContent(null);
            tipText.setText("请把电视和手机连到同一个 Wi-Fi / 路由器，连上后这里会自动显示二维码");
        } else {
            urlText.setText("服务启动失败");
            codeText.setText("");
            qr.setContent(null);
            tipText.setText(server.getError() == null ? "请检查端口是否被占用" : server.getError());
        }

        List<StoredFile> files = server.listFiles();
        adapter.setItems(files);
        countText.setText("共 " + files.size() + " 个");
        boolean empty = files.isEmpty();
        emptyText.setVisibility(empty ? View.VISIBLE : View.GONE);
        listView.setVisibility(empty ? View.GONE : View.VISIBLE);
    }
}