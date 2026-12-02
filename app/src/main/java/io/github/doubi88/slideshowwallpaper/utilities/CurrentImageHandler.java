package io.github.doubi88.slideshowwallpaper.utilities;

import android.content.Context;
import android.content.res.Resources;
import android.net.Uri;
import android.util.Log;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Timer;
import java.util.TimerTask;

import io.github.doubi88.slideshowwallpaper.R;
import io.github.doubi88.slideshowwallpaper.preferences.SharedPreferencesManager;

public class CurrentImageHandler {

    private int currentIndex;
    private ImageInfo currentImage;

    private SharedPreferencesManager manager;
    private int width;
    private int height;

    private boolean runnable;

    private Timer currentTimer;

    private ArrayList<NextImageListener> nextImageListeners;

    public CurrentImageHandler(SharedPreferencesManager manager, int width, int height) {
        this.manager = manager;
        this.width = width;
        this.height = height;
        this.runnable = true;
        nextImageListeners = new ArrayList<>(1);
    }

    public void addNextImageListener(NextImageListener l) {
        this.nextImageListeners.add(l);
    }
    public void removeNextImageListener(NextImageListener l) {
        this.nextImageListeners.remove(l);
    }

    private void notifyNextImageListeners(ImageInfo i) {
        for (NextImageListener l : nextImageListeners) {
            l.nextImage(i);
        }
    }

    public ImageInfo getCurrentImage() {
        return currentImage;
    }

    public int getCurrentIndex() {
        return currentIndex;
    }

    public void setDimensions(int width, int height, Context context) {
        this.width = width;
        this.height = height;
        updateAfter(context, 0);
    }

    public void startTimer(Context context) {
        runnable = true;
        long update = calculateNextUpdateInSeconds(context);
        updateAfter(context, update);
    }

    public void updateAfter(Context context, long delay) {
        if (currentTimer != null) {
            currentTimer.cancel();
            currentTimer = null;
        }
        if (runnable) {
            currentTimer = new Timer("CurrentImageHandlerTimer");
            currentTimer.schedule(new Runner(context), delay < 0 ? 0 : delay);
        }
    }

    public void stop() {
        runnable = false;
        if (currentTimer != null) {
            currentTimer.cancel();
            currentTimer = null;
        }
    }

    public boolean isStarted() {
        return currentTimer != null && runnable;
    }

    public class Runner extends TimerTask {
        private Context context;

        public Runner(Context context) {
            this.context = context;
        }
        @Override
        public void run() {
            if (loadNextImage(context)) {
                notifyNextImageListeners(currentImage);
            }

            if (runnable) {
                startTimer(context);
            }
        }
    }

    private boolean loadNextImage(Context context) {
        List<Uri> uris = manager.getImageUris(manager.getCurrentOrdering(context.getResources()));
        if (uris.isEmpty()) {
            boolean updated = currentImage != null;
            currentImage = null;
            return updated;
        }

        int index = getNextIndex(context, uris.size());
        for (int attempts = 0; attempts < uris.size(); attempts++) {
            Uri uri = uris.get(index);
            if (currentImage != null && uri.equals(currentImage.getUri())) {
                if (attempts == 0) {
                    currentIndex = index;
                    manager.setCurrentIndex(index);
                    return false;
                }
                index = (index + 1) % uris.size();
                continue;
            }
            try {
                ImageInfo candidate = ImageLoader.loadImage(uri, context, width, height, false);
                if (candidate.getImage() != null) {
                    currentImage = candidate;
                    currentIndex = index;
                    manager.setCurrentIndex(index);
                    return true;
                }
            } catch (IOException | SecurityException | IllegalArgumentException e) {
                Log.w(CurrentImageHandler.class.getSimpleName(), "Skipping an unreadable image");
            }
            index = (index + 1) % uris.size();
        }
        return false;
    }

    private int getNextIndex(Context context, int countUris) {
        int currentImageIndex = Math.max(0, manager.getCurrentIndex()) % countUris;
        long nextUpdate = calculateNextUpdateInSeconds(context);
        if (nextUpdate <= 0) {
            int delay = getDelaySeconds(context);
            while (nextUpdate <= 0) {
                currentImageIndex++;

                if (currentImageIndex >= countUris) {
                    currentImageIndex = 0;
                }

                nextUpdate += delay;
            }
            manager.setLastUpdate(System.currentTimeMillis());
        }
        return currentImageIndex;
    }

    private long calculateNextUpdateInSeconds(Context context) {
        long lastUpdate = manager.getLastUpdate();
        long result = 0;
        if (lastUpdate > 0) {
            int delaySeconds = getDelaySeconds(context);
            long current = System.currentTimeMillis();
            result = delaySeconds - ((current - lastUpdate) / 1000); // Difference between delay and elapsed time since last update in seconds
        }
        return result;
    }

    private int getDelaySeconds(Context context) {
        Resources resources = context.getResources();
        int seconds = 5;
        try {
            seconds = manager.getSecondsBetweenImages();
            String[] entries = resources.getStringArray(R.array.seconds_values);
            seconds = CompatibilityHelpers.getNextAvailableSecondsEntry(seconds, entries); // Because of the update of the seconds entries (Issue #14), we have to find the nearest entry here.
        } catch (NumberFormatException e) {
            Log.e(CurrentImageHandler.class.getSimpleName(), "Invalid number", e);
        }
        return seconds;
    }

}
