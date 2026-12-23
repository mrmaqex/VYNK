package com.vynk.app.calling;

import android.content.Context;
import android.hardware.Camera;
import android.os.Build;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.util.List;

/** Local camera preview for video calls using the framework Camera API (works from Android 2.2). */
public class CameraPreview extends SurfaceView implements SurfaceHolder.Callback {
    public interface Listener {
        void onCameraError(String message);
    }

    private Camera camera;
    private boolean wantFront = true;
    private boolean surfaceReady;
    private Listener listener;
    private boolean opened;

    public CameraPreview(Context context) {
        super(context);
        getHolder().addCallback(this);
        getHolder().setType(SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS);
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    public static int cameraCount() {
        try {
            if (Build.VERSION.SDK_INT >= 9) return Math.max(1, Camera.getNumberOfCameras());
        } catch (Throwable ignored) {
        }
        return 1;
    }

    public static boolean hasMultipleCameras() {
        try {
            return Build.VERSION.SDK_INT >= 9 && Camera.getNumberOfCameras() > 1;
        } catch (Throwable t) {
            return false;
        }
    }

    public void toggleCamera() {
        wantFront = !wantFront;
        if (surfaceReady) {
            releaseCamera();
            openCamera();
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        surfaceReady = true;
        openCamera();
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        surfaceReady = false;
        releaseCamera();
    }

    private void openCamera() {
        if (camera != null) return;
        try {
            if (Build.VERSION.SDK_INT >= 9) {
                int count = Camera.getNumberOfCameras();
                int chosen = -1;
                int wanted = wantFront ? Camera.CameraInfo.CAMERA_FACING_FRONT : Camera.CameraInfo.CAMERA_FACING_BACK;
                Camera.CameraInfo info = new Camera.CameraInfo();
                for (int i = 0; i < count; i++) {
                    Camera.getCameraInfo(i, info);
                    if (info.facing == wanted) {
                        chosen = i;
                        break;
                    }
                }
                if (chosen < 0) {
                    for (int i = 0; i < count; i++) {
                        Camera.getCameraInfo(i, info);
                        if (info.facing != wanted) {
                            chosen = i;
                            break;
                        }
                    }
                }
                if (chosen < 0) chosen = 0;
                camera = Camera.open(chosen);
            } else {
                camera = Camera.open();
            }
            if (camera == null) return;
            try {
                camera.setDisplayOrientation(90);
            } catch (Throwable ignored) {
            }
            try {
                Camera.Parameters params = camera.getParameters();
                List<Camera.Size> sizes = params.getSupportedPreviewSizes();
                if (sizes != null && !sizes.isEmpty()) {
                    Camera.Size best = sizes.get(0);
                    long bestDiff = Long.MAX_VALUE;
                    for (Camera.Size s : sizes) {
                        long diff = Math.abs((long) s.width * s.height - 320L * 240L);
                        if (diff < bestDiff) {
                            bestDiff = diff;
                            best = s;
                        }
                    }
                    params.setPreviewSize(best.width, best.height);
                }
                camera.setParameters(params);
            } catch (Throwable ignored) {
            }
            camera.setPreviewDisplay(getHolder());
            camera.startPreview();
            opened = true;
        } catch (Throwable t) {
            releaseCamera();
            if (listener != null) listener.onCameraError("Camera preview is not available on this device.");
        }
    }

    private void releaseCamera() {
        opened = false;
        if (camera != null) {
            try {
                camera.stopPreview();
            } catch (Throwable ignored) {
            }
            try {
                camera.release();
            } catch (Throwable ignored) {
            }
            camera = null;
        }
    }

    public void release() {
        surfaceReady = false;
        releaseCamera();
    }
}
