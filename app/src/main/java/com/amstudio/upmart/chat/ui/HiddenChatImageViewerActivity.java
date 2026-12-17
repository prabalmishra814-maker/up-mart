package com.amstudio.upmart.chat.ui;

import android.os.Bundle;
import android.view.WindowManager;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import com.amstudio.upmart.R;
import com.amstudio.upmart.utils.StatusBarUtils;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.github.chrisbanes.photoview.PhotoView;
import java.util.Arrays;

/**
 * Displays decrypted E2EE images purely from RAM with disk cache disabled and FLAG_SECURE enabled.
 */
public class HiddenChatImageViewerActivity extends AppCompatActivity {

    private static volatile byte[] pendingInMemoryImage;
    private byte[] activeBytes;

    public static void setPendingImageBytes(@NonNull byte[] bytes) {
        pendingInMemoryImage = Arrays.copyOf(bytes, bytes.length);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(R.layout.activity_hidden_chat_image_viewer);
        StatusBarUtils.applyDarkStatusBar(this, R.id.chat_image_viewer_root);

        findViewById(R.id.btn_viewer_close).setOnClickListener(v -> finish());

        activeBytes = pendingInMemoryImage;
        pendingInMemoryImage = null;

        PhotoView photoView = findViewById(R.id.pv_chat_image);
        if (activeBytes != null && activeBytes.length > 0) {
            Glide.with(this)
                    .load(activeBytes)
                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                    .skipMemoryCache(true)
                    .into(photoView);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (activeBytes != null) {
            Arrays.fill(activeBytes, (byte) 0);
            activeBytes = null;
        }
    }
}
