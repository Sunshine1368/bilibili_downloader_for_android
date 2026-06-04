package uno.toolkit.bilibilidownloader;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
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
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.textfield.TextInputEditText;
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

    // ===== 用户页控件 =====
    private ShapeableImageView ivAvatar;
    private TextView tvUserName, tvUserUid;
    private MaterialButton btnLogin, btnLogout;

    // ===== 设置页控件 =====
    private RadioGroup rgVideoQuality, rgAudioQuality;

    // ===== 导航 =====
    private BottomNavigationView navView;

    // ===== 数据 =====
    private String currentCid = "";
    private String currentTitle = "";
    private String videoUrl = "";
    private String audioUrl = "";

    private List<DownloadTask> taskList = new ArrayList<>();
    private TaskAdapter taskAdapter;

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
                    break;
                }
            }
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

        // 用户页
        ivAvatar = findViewById(R.id.ivAvatar);
        tvUserName = findViewById(R.id.tvUserName);
        tvUserUid = findViewById(R.id.tvUserUid);
        btnLogin = findViewById(R.id.btnLogin);
        btnLogout = findViewById(R.id.btnLogout);

        btnLogin.setOnClickListener(v ->
                startActivity(new Intent(this, LoginWebViewActivity.class)));
        btnLogout.setOnClickListener(v -> logout());

        // 设置页
        rgVideoQuality = findViewById(R.id.rgVideoQuality);
        rgAudioQuality = findViewById(R.id.rgAudioQuality);

        // 导航
        navView = findViewById(R.id.bottomNavigation);
    }

    private void setupBottomNav() {
        navView.setOnItemSelectedListener(item -> {
            View pageDownload = findViewById(R.id.pageDownload);
            View pageSettings = findViewById(R.id.pageSettings);
            View pageUser = findViewById(R.id.pageUser);

            int id = item.getItemId();
            pageDownload.setVisibility(id == R.id.nav_download ? View.VISIBLE : View.GONE);
            pageSettings.setVisibility(id == R.id.nav_settings ? View.VISIBLE : View.GONE);
            pageUser.setVisibility(id == R.id.nav_user ? View.VISIBLE : View.GONE);
            return true;
        });
        navView.setSelectedItemId(R.id.nav_download);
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
            tvUserName.setText("未登录");
            tvUserUid.setText("");
            ivAvatar.setImageResource(R.drawable.ic_person);
            navView.getMenu().findItem(R.id.nav_user).setIcon(
                    ContextCompat.getDrawable(this, R.drawable.ic_person));
            btnLogin.setVisibility(View.VISIBLE);
            btnLogout.setVisibility(View.GONE);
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
                        String name = data.get("uname").getAsString();
                        String face = data.get("face").getAsString();
                        String uid = data.get("mid").getAsString();

                        tvUserName.setText(name);
                        tvUserUid.setText("UID: " + uid);
                        btnLogin.setVisibility(View.GONE);
                        btnLogout.setVisibility(View.VISIBLE);

                        // 加载头像到用户页
                        Glide.with(MainActivity.this)
                                .load(face)
                                .circleCrop()
                                .placeholder(R.drawable.ic_person)
                                .into(ivAvatar);

                        // 加载头像到底部导航栏用户图标
                        Glide.with(MainActivity.this)
                                .asBitmap()
                                .load(face)
                                .circleCrop()
                                .placeholder(R.drawable.ic_person)
                                .into(new CustomTarget<Bitmap>() {
                                    @Override
                                    public void onResourceReady(@NonNull Bitmap bitmap,
                                            @Nullable Transition<? super Bitmap> transition) {
                                        RoundedBitmapDrawable drawable =
                                                RoundedBitmapDrawableFactory.create(getResources(), bitmap);
                                        drawable.setCircular(true);
                                        navView.getMenu().findItem(R.id.nav_user).setIcon(drawable);
                                    }

                                    @Override
                                    public void onLoadCleared(@Nullable Drawable placeholder) {
                                        navView.getMenu().findItem(R.id.nav_user)
                                                .setIcon(ContextCompat.getDrawable(
                                                        MainActivity.this, R.drawable.ic_person));
                                    }
                                });
                    } else {
                        // Cookie 失效
                        Utils.saveCookie(MainActivity.this, "");
                        checkLoginStatus();
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Call<JsonObject> call, @NonNull Throwable t) {
                // 网络错误，保持当前状态
            }
        });
    }

    private void logout() {
        Utils.saveCookie(this, "");
        checkLoginStatus();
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
                        navView.setSelectedItemId(R.id.nav_download);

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
    // RecyclerView 适配器
    // ========================================================================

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