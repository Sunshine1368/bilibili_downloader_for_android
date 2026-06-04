package uno.toolkit.bilibilidownloader;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.ArrayAdapter;
import android.widget.PopupWindow;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MainActivity extends AppCompatActivity {

    // ===== 下载页控件 =====
    private TextInputEditText etBvId, etArtist;
    private TextView tvVideoTitle;
    private View layoutActions;
    private Spinner spinnerAudioFormat;
    private RecyclerView rvTasks;

    // ===== 设置页控件 =====
    private RadioGroup rgVideoQuality, rgAudioQuality;

    // ===== 导航 =====
    private ShapeableImageView navUserIcon;
    private int currentTab = -1;

    // ===== 整体进度 & 菜单 =====
    private CircularProgressIndicator overallProgressIndicator;
    private PopupWindow progressMenu;

    // ===== 数据 =====
    private String currentCid = "";
    private String currentTitle = "";
    private String videoUrl = "";
    private String audioUrl = "";

    private List<DownloadTask> taskList = new ArrayList<>();
    private TaskAdapter taskAdapter;
    private String userUid = "";

    // ===== 下载进度广播 =====
    private final BroadcastReceiver progressReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String id = intent.getStringExtra("id");
            int progress = intent.getIntExtra("progress", 0);
            String status = intent.getStringExtra("status");

            for (int i = 0; i < taskList.size(); i++) {
                if (taskList.get(i).id.equals(id)) {
                    taskList.get(i).progress = progress;
                    taskList.get(i).status = status;
                    taskAdapter.notifyItemChanged(i);
                    if (progressMenu != null) {
                        ProgressMenuAdapter adapter = (ProgressMenuAdapter) ((RecyclerView) progressMenu.getContentView().findViewById(R.id.popupTaskList)).getAdapter();
                        if (adapter != null) adapter.notifyItemChanged(i);
                    }
                    break;
                }
            }
            updateOverallProgress();
        }
    };

    // ========================================================================
    // 生命周期
    // ========================================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
            }
        }

        initViews();
        setupBottomNav();
        setupSettings();
        checkLoginStatus();
        loadSettings();

        ContextCompat.registerReceiver(
                this,
                progressReceiver,
                new IntentFilter("DOWNLOAD_PROGRESS"),
                ContextCompat.RECEIVER_NOT_EXPORTED
        );
    }

    @Override
    protected void onResume() {
        super.onResume();
        checkLoginStatus();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        unregisterReceiver(progressReceiver);
    }

    // ========================================================================
    // 初始化
    // ========================================================================

    private void initViews() {
        // 下载页
        etBvId = findViewById(R.id.etBvId);
        tvVideoTitle = findViewById(R.id.tvVideoTitle);
        layoutActions = findViewById(R.id.layoutActions);
        spinnerAudioFormat = findViewById(R.id.spinnerAudioFormat);
        etArtist = findViewById(R.id.etArtist);
        rvTasks = findViewById(R.id.rvTasks);

        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, AudioFormatSelector.getFormats());
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerAudioFormat.setAdapter(adapter);

        rvTasks.setLayoutManager(new LinearLayoutManager(this));
        taskAdapter = new TaskAdapter();
        rvTasks.setAdapter(taskAdapter);

        findViewById(R.id.btnParse).setOnClickListener(v -> parseVideo());
        findViewById(R.id.btnDownloadVideo).setOnClickListener(v -> startDownload(DownloadTask.TYPE_VIDEO));
        findViewById(R.id.btnDownloadAudio).setOnClickListener(v -> startDownload(DownloadTask.TYPE_AUDIO));
        findViewById(R.id.btnDownloadDanmaku).setOnClickListener(v -> startDownload(DownloadTask.TYPE_DANMAKU));

        // 设置页
        rgVideoQuality = findViewById(R.id.rgVideoQuality);
        rgAudioQuality = findViewById(R.id.rgAudioQuality);

        // 导航
        navUserIcon = findViewById(R.id.navUserIcon);

        // 整体进度
        overallProgressIndicator = findViewById(R.id.overallProgressIndicator);
        findViewById(R.id.btnOverallProgress).setOnClickListener(v -> showProgressMenu());
    }

    private void setupBottomNav() {
        findViewById(R.id.navDownload).setOnClickListener(v -> switchTab(0));
        findViewById(R.id.navSettings).setOnClickListener(v -> switchTab(1));
        findViewById(R.id.navUser).setOnClickListener(v -> switchTab(2));
        findViewById(R.id.navUser).setOnLongClickListener(v -> {
            View popupView = getLayoutInflater().inflate(R.layout.popup_logout, null);
            PopupWindow popup = new PopupWindow(popupView,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, true);
            popup.setElevation(8);
            popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                    android.graphics.Color.TRANSPARENT));
            popupView.findViewById(R.id.btnLogoutPopup).setOnClickListener(x -> {
                logout();
                popup.dismiss();
            });
            popupView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            popup.showAtLocation(v, android.view.Gravity.NO_GRAVITY,
                    loc[0] + v.getWidth() / 2 - popupView.getMeasuredWidth() / 2,
                    loc[1] - popupView.getMeasuredHeight());
            return true;
        });
        switchTab(0);
    }

    private void switchTab(int tab) {
        if (tab == currentTab) return;
        currentTab = tab;

        findViewById(R.id.pageDownload).setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        findViewById(R.id.pageSettings).setVisibility(tab == 1 ? View.VISIBLE : View.GONE);
        findViewById(R.id.pageUser).setVisibility(tab == 2 ? View.VISIBLE : View.GONE);

        // 清除所有选中背景
        View downloadBg = findViewById(R.id.navDownloadBg);
        View settingsBg = findViewById(R.id.navSettingsBg);
        View userBg = findViewById(R.id.navUserBg);
        downloadBg.setBackground(null);
        settingsBg.setBackground(null);
        userBg.setBackground(null);

        // 圆形阴影选中指示器
        View target = tab == 0 ? downloadBg : tab == 1 ? settingsBg : userBg;
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.argb(20, 0, 0, 0));
        target.setBackground(circle);

        // 用户页加载 B站 WebView
        if (tab == 2) {
            WebView webView = findViewById(R.id.webViewUser);
            if (webView != null && webView.getUrl() == null) {
                webView.setWebViewClient(new android.webkit.WebViewClient());
                WebSettings ws = webView.getSettings();
                ws.setJavaScriptEnabled(true);
                ws.setDomStorageEnabled(true);
                ws.setUserAgentString(ws.getUserAgentString() + " BiliDownloader");
                String cookie = Utils.getCookie(this);
                if (!cookie.isEmpty()) {
                    android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
                    cm.setCookie("https://m.bilibili.com", cookie);
                    cm.setCookie("https://space.bilibili.com", cookie);
                }
                webView.loadUrl("https://m.bilibili.com/space");
            }
        }
    }

    private void setupSettings() {
        // 画质选择
        rgVideoQuality.setOnCheckedChangeListener((group, checkedId) -> {
            int qn;
            if (checkedId == R.id.rbVideo360P) qn = 16;
            else if (checkedId == R.id.rbVideo480P) qn = 32;
            else if (checkedId == R.id.rbVideo720P) qn = 64;
            else if (checkedId == R.id.rbVideo4K) qn = 120;
            else qn = 80; // 1080P
            Utils.setVideoQuality(this, qn);
        });

        // 音质选择
        rgAudioQuality.setOnCheckedChangeListener((group, checkedId) -> {
            String quality;
            if (checkedId == R.id.rbAudioLow) quality = "low";
            else if (checkedId == R.id.rbAudioMedium) quality = "medium";
            else quality = "high";
            Utils.setAudioQuality(this, quality);
        });
    }

    private void loadSettings() {
        int qn = Utils.getVideoQuality(this);
        int videoRbId;
        if (qn <= 16) videoRbId = R.id.rbVideo360P;
        else if (qn <= 32) videoRbId = R.id.rbVideo480P;
        else if (qn <= 64) videoRbId = R.id.rbVideo720P;
        else if (qn >= 120) videoRbId = R.id.rbVideo4K;
        else videoRbId = R.id.rbVideo1080P;
        rgVideoQuality.check(videoRbId);

        String audioQuality = Utils.getAudioQuality(this);
        int audioRbId;
        switch (audioQuality) {
            case "low": audioRbId = R.id.rbAudioLow; break;
            case "medium": audioRbId = R.id.rbAudioMedium; break;
            default: audioRbId = R.id.rbAudioHigh; break;
        }
        rgAudioQuality.check(audioRbId);
    }

    // ========================================================================
    // 登录 / 用户信息
    // ========================================================================

    private void checkLoginStatus() {
        String cookie = Utils.getCookie(this);
        if (!cookie.isEmpty()) {
            fetchUserInfo();
        } else {
            navUserIcon.setImageResource(R.drawable.ic_person);
        }
    }

    private void fetchUserInfo() {
        RetrofitClient.getApi(this).getNavInfo().enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(@NonNull Call<JsonObject> call, @NonNull Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject body = response.body();
                    if (body.get("code").getAsInt() == 0) {
                        JsonObject data = body.getAsJsonObject("data");
                        String face = data.get("face").getAsString();
                        userUid = data.get("mid").getAsString();

                        // 加载头像到底部导航栏用户图标
                        Glide.with(MainActivity.this)
                                .load(face)
                                .circleCrop()
                                .placeholder(R.drawable.ic_person)
                                .into(navUserIcon);
                    } else {
                        Utils.saveCookie(MainActivity.this, "");
                        checkLoginStatus();
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<JsonObject> call, @NonNull Throwable t) {
            }
        });
    }

    private void logout() {
        Utils.saveCookie(this, "");
        navUserIcon.setImageResource(R.drawable.ic_person);
        android.webkit.CookieManager.getInstance().removeAllCookies(null);
        Toast.makeText(this, "已退出登录", Toast.LENGTH_SHORT).show();
    }

    // ========================================================================
    // 视频解析
    // ========================================================================

    private void parseVideo() {
        String bvId = etBvId.getText().toString().trim();
        if (bvId.isEmpty()) {
            Toast.makeText(this, "请输入BV号", Toast.LENGTH_SHORT).show();
            return;
        }

        layoutActions.setVisibility(View.GONE);
        tvVideoTitle.setText("解析中...");

        RetrofitClient.getApi(this).getVideoInfo(bvId).enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(@NonNull Call<JsonObject> call, @NonNull Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject body = response.body();
                    if (body.get("code").getAsInt() == 0) {
                        JsonObject data = body.getAsJsonObject("data");
                        currentCid = data.get("cid").getAsString();
                        currentTitle = data.get("title").getAsString();
                        tvVideoTitle.setText(currentTitle);
                        getPlayUrl(bvId, currentCid);
                    } else {
                        tvVideoTitle.setText("解析失败: " + body.get("message").getAsString());
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<JsonObject> call, @NonNull Throwable t) {
                tvVideoTitle.setText("网络请求失败");
            }
        });
    }

    private void getPlayUrl(String bvid, String cid) {
        int qn = Utils.getVideoQuality(this);
        RetrofitClient.getApi(this).getPlayUrl(bvid, cid, qn, 4048)
                .enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(@NonNull Call<JsonObject> call, @NonNull Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        JsonObject data = response.body().getAsJsonObject("data");
                        JsonObject dash = data.getAsJsonObject("dash");

                        // 选择视频流（取最高画质）
                        JsonArray videos = dash.getAsJsonArray("video");
                        if (videos.size() > 0) {
                            videoUrl = videos.get(0).getAsJsonObject().get("base_url").getAsString();
                        }

                        // 根据音质设置选择音频流
                        JsonArray audios = dash.getAsJsonArray("audio");
                        if (audios.size() > 0) {
                            List<JsonObject> audioList = new ArrayList<>();
                            for (int i = 0; i < audios.size(); i++) {
                                audioList.add(audios.get(i).getAsJsonObject());
                            }
                            audioList.sort((a, b) ->
                                    a.get("bandwidth").getAsInt() - b.get("bandwidth").getAsInt());

                            String audioQuality = Utils.getAudioQuality(MainActivity.this);
                            int index;
                            switch (audioQuality) {
                                case "low":    index = 0; break;
                                case "medium": index = audioList.size() > 2 ? audioList.size() / 2 : 0; break;
                                default:       index = audioList.size() - 1; break;
                            }
                            audioUrl = audioList.get(index).get("base_url").getAsString();
                        }

                        layoutActions.setVisibility(View.VISIBLE);

                        // 切换到下载页
                        switchTab(0);

                    } catch (Exception e) {
                        tvVideoTitle.setText("未获取到播放流(请确保已登录或视频存在)");
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<JsonObject> call, @NonNull Throwable t) {
                tvVideoTitle.setText("播放流获取失败");
            }
        });
    }

    // ========================================================================
    // 下载
    // ========================================================================

    private void startDownload(int type) {
        if (type == DownloadTask.TYPE_VIDEO && (videoUrl == null || videoUrl.isEmpty())) {
            Toast.makeText(this, "未能获取到视频直链，请尝试登录或更换BV号", Toast.LENGTH_SHORT).show();
            return;
        }
        if (type == DownloadTask.TYPE_AUDIO && (audioUrl == null || audioUrl.isEmpty())) {
            Toast.makeText(this, "未能获取到音频直链，请尝试登录或更换BV号", Toast.LENGTH_SHORT).show();
            return;
        }

        String id = String.valueOf(System.currentTimeMillis());
        String format = spinnerAudioFormat.getSelectedItem().toString();

        DownloadTask task = new DownloadTask(id, currentTitle, type, format);
        taskList.add(task);
        taskAdapter.notifyItemInserted(taskList.size() - 1);
        updateOverallProgress();

        Intent intent = new Intent(this, DownloadService.class);
        intent.setAction(DownloadService.ACTION_START);
        intent.putExtra("id", id);
        intent.putExtra("type", type);
        intent.putExtra("title", currentTitle);
        intent.putExtra("cid", currentCid);
        intent.putExtra("videoUrl", videoUrl);
        intent.putExtra("audioUrl", audioUrl);
        intent.putExtra("format", format);
        intent.putExtra("artist", etArtist.getText().toString().trim());

        ContextCompat.startForegroundService(this, intent);
    }

    private void cancelTask(String id) {
        Intent intent = new Intent(this, DownloadService.class);
        intent.setAction(DownloadService.ACTION_CANCEL);
        intent.putExtra("id", id);
        startService(intent);
    }

    // ========================================================================
    // 整体进度 & 覆盖层
    // ========================================================================

    private void updateOverallProgress() {
        if (taskList.isEmpty()) {
            overallProgressIndicator.setProgress(0);
            overallProgressIndicator.setIndicatorColor(
                    ContextCompat.getColor(this, R.color.md_theme_primary));
            return;
        }

        int total = taskList.size();
        int sum = 0;
        int done = 0;
        int failed = 0;
        for (DownloadTask t : taskList) {
            sum += t.progress;
            if ("完成".equals(t.status)) done++;
            else if (t.status != null && (t.status.contains("失败") || t.status.contains("出错"))) failed++;
        }

        int avg = sum / total;
        overallProgressIndicator.setProgress(avg);

        if (done + failed == total) {
            if (failed > 0) {
                overallProgressIndicator.setIndicatorColor(
                        ContextCompat.getColor(this, android.R.color.holo_red_dark));
            } else {
                overallProgressIndicator.setIndicatorColor(
                        ContextCompat.getColor(this, android.R.color.holo_green_dark));
            }
        } else {
            overallProgressIndicator.setIndicatorColor(
                    ContextCompat.getColor(this, R.color.md_theme_primary));
        }
    }

    private boolean isTaskFailed(DownloadTask t) {
        return t.status != null && (t.status.contains("失败") || t.status.contains("出错"));
    }

    // ========================================================================
    // 进度菜单（PopupWindow）
    // ========================================================================

    private void showProgressMenu() {
        if (taskList.isEmpty()) return;
        if (progressMenu != null && progressMenu.isShowing()) {
            progressMenu.dismiss();
            return;
        }

        View popupView = LayoutInflater.from(this).inflate(R.layout.popup_progress_menu, null);
        RecyclerView rv = popupView.findViewById(R.id.popupTaskList);
        rv.setLayoutManager(new LinearLayoutManager(this));
        rv.setAdapter(new ProgressMenuAdapter());

        progressMenu = new PopupWindow(
                popupView,
                (int) (getResources().getDisplayMetrics().density * 280),
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true
        );
        progressMenu.setElevation(8);
        progressMenu.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                android.graphics.Color.TRANSPARENT));
        progressMenu.setOnDismissListener(() -> progressMenu = null);

        View anchor = findViewById(R.id.btnOverallProgress);
        progressMenu.showAsDropDown(anchor, 0, 0);
    }

    // ========================================================================
    // 进度菜单适配器
    // ========================================================================

    class ProgressMenuAdapter extends RecyclerView.Adapter<ProgressMenuAdapter.ViewHolder> {
        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ViewHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_overlay_task, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            DownloadTask task = taskList.get(position);

            String prefix = task.type == DownloadTask.TYPE_VIDEO ? "[视频] " :
                    (task.type == DownloadTask.TYPE_AUDIO ? "[音频] " : "[弹幕] ");
            holder.name.setText(prefix + task.title);

            if ("完成".equals(task.status)) {
                holder.progress.setIndicatorColor(
                        ContextCompat.getColor(MainActivity.this, android.R.color.holo_green_dark));
                holder.progress.setProgress(100);
            } else if (isTaskFailed(task)) {
                holder.progress.setIndicatorColor(
                        ContextCompat.getColor(MainActivity.this, android.R.color.holo_red_dark));
                holder.progress.setProgress(100);
            } else {
                holder.progress.setIndicatorColor(
                        ContextCompat.getColor(MainActivity.this, R.color.md_theme_primary));
                holder.progress.setProgress(task.progress);
            }
        }

        @Override
        public int getItemCount() {
            return taskList.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            CircularProgressIndicator progress;
            TextView text, name;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                progress = itemView.findViewById(R.id.overlayItemProgress);
                text = itemView.findViewById(R.id.overlayItemText);
                name = itemView.findViewById(R.id.overlayItemName);
            }
        }
    }

    class TaskAdapter extends RecyclerView.Adapter<TaskAdapter.ViewHolder> {
        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ViewHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_download_task, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            DownloadTask task = taskList.get(position);
            String typeStr = task.type == DownloadTask.TYPE_VIDEO ? "[视频] " :
                    (task.type == DownloadTask.TYPE_AUDIO ? "[音频] " : "[弹幕] ");
            holder.tvName.setText(typeStr + task.title);
            holder.tvStatus.setText(task.status);
            holder.progressBar.setProgress(task.progress);

            holder.btnCancel.setOnClickListener(v -> cancelTask(task.id));
            if (task.status.equals("完成") || task.status.equals("已取消")) {
                holder.btnCancel.setVisibility(View.GONE);
            } else {
                holder.btnCancel.setVisibility(View.VISIBLE);
            }
        }

        @Override
        public int getItemCount() {
            return taskList.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvName, tvStatus;
            ProgressBar progressBar;
            MaterialButton btnCancel;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                tvName = itemView.findViewById(R.id.tvTaskName);
                tvStatus = itemView.findViewById(R.id.tvTaskStatus);
                progressBar = itemView.findViewById(R.id.pbTask);
                btnCancel = itemView.findViewById(R.id.btnCancelTask);
            }
        }
    }

}