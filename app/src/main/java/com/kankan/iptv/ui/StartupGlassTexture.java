// SPDX-License-Identifier: MIT
package com.kankan.iptv.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.Surface;
import android.view.TextureView;
import com.kankan.iptv.R;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** The same spectral glass on Android 5+, isolated from the player's GL context. */
final class StartupGlassTexture extends TextureView implements TextureView.SurfaceTextureListener {
    private static final int SIZE = 1536;
    private final Bitmap mark, words;
    private final StartupGlassScene scene;
    private final Runnable firstFrame, fallback;
    private final AtomicBoolean queued = new AtomicBoolean();
    private Handler worker;
    private Renderer renderer;
    private volatile float filmTime;
    private volatile boolean released;
    private boolean presented;

    StartupGlassTexture(Context context, StartupBrandMark brand, Runnable firstFrame, Runnable fallback) {
        super(context);
        mark = brand.original();
        words = brand.wordmark();
        scene = new StartupGlassScene(brand);
        this.firstFrame = firstFrame;
        this.fallback = fallback;
        setOpaque(false);
        setSurfaceTextureListener(this);
    }

    void setFilmTime(float time) {
        filmTime = time;
        Handler handler = worker;
        Renderer target = renderer;
        if (released || handler == null || !queued.compareAndSet(false, true)) return;
        handler.post(() -> {
            queued.set(false);
            if (released || target.closed) return;
            try { target.draw(filmTime); }
            catch (RuntimeException error) { failed(error); }
        });
    }

    private void failed(RuntimeException error) {
        if (released) return;
        Log.w("StartupIntro", "OpenGL glass unavailable; using native fallback", error);
        post(() -> { if (!released) fallback.run(); });
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
        if (released) { texture.release(); return; }
        texture.setDefaultBufferSize(SIZE, SIZE);
        HandlerThread thread = new HandlerThread("Startup glass");
        thread.start();
        worker = new Handler(thread.getLooper());
        Renderer target = new Renderer(texture, thread);
        renderer = target;
        worker.post(() -> {
            if (released) return;
            try {
                target.initialize();
                target.draw(filmTime);
                Log.d("StartupIntro", "glass backend=OpenGL spectral");
            } catch (RuntimeException error) { failed(error); }
        });
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
        surface.setDefaultBufferSize(SIZE, SIZE);
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture surface) {
        if (released || presented) return;
        presented = true;
        postOnAnimation(firstFrame);
    }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        stopRenderer();
        // The GL thread releases the texture after destroying its EGL surface.
        return false;
    }

    void release() {
        released = true;
        removeCallbacks(firstFrame);
        stopRenderer();
    }

    private void stopRenderer() {
        Handler handler = worker;
        Renderer target = renderer;
        worker = null;
        renderer = null;
        if (handler != null) handler.post(target::close);
    }

    static String fragmentSource(String agsl) {
        String body = agsl.replace("uniform shader mark;", "uniform sampler2D mark;")
                .replace("uniform shader wordmark;", "uniform sampler2D wordmark;")
                .replace("float2", "vec2").replace("float3", "vec3")
                .replace("float4", "vec4").replace("half4", "vec4")
                .replace("mark.eval(original)", "sampleMark(original)")
                .replace("wordmark.eval(", "sampleWords(")
                .replace("vec4 main(vec2 pos)", "vec4 glass(vec2 pos)");
        int firstFunction = body.indexOf("float square(");
        String samples = "vec4 sampleMark(vec2 p) { return texture2D(mark, (p + 128.0) / 256.0); }\n"
                + "vec4 sampleWords(vec2 p) { return texture2D(wordmark, (p + vec2(192.0,96.0)) / vec2(384.0,192.0)); }\n";
        return "precision highp float;\n" + body.substring(0, firstFunction) + samples
                + body.substring(firstFunction)
                + "\nvoid main() { vec2 p = vec2(gl_FragCoord.x, " + SIZE + ".0 - gl_FragCoord.y) / "
                + SIZE + ".0 * 432.0 - 216.0; gl_FragColor = glass(p); }\n";
    }

    private final class Renderer {
        private final SurfaceTexture texture;
        private final HandlerThread thread;
        private final FloatBuffer quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder())
                .asFloatBuffer().put(new float[]{-1,-1, 1,-1, -1,1, 1,1});
        private final Map<String, Integer> locations = new HashMap<>();
        private final StartupGlassScene.Uniforms uniforms = this::uniform;
        private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
        private EGLContext context = EGL14.EGL_NO_CONTEXT;
        private EGLSurface window = EGL14.EGL_NO_SURFACE;
        private Surface surface;
        private int optics, bloom, framebuffer;
        private final int[] textures = new int[3];
        private boolean closed;

        Renderer(SurfaceTexture texture, HandlerThread thread) { this.texture = texture; this.thread = thread; }

        void initialize() {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version = new int[2];
            require(EGL14.eglInitialize(display, version, 0, version, 1), "EGL initialize");
            int[] attributes = {EGL14.EGL_RED_SIZE,8, EGL14.EGL_GREEN_SIZE,8, EGL14.EGL_BLUE_SIZE,8,
                    EGL14.EGL_ALPHA_SIZE,8, EGL14.EGL_RENDERABLE_TYPE,4,
                    EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT, EGL14.EGL_NONE};
            EGLConfig[] configs = new EGLConfig[1];
            int[] count = new int[1];
            require(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0)
                    && count[0] > 0, "EGL config");
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                    new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE}, 0);
            surface = new Surface(texture);
            window = EGL14.eglCreateWindowSurface(display, configs[0], surface, new int[]{EGL14.EGL_NONE}, 0);
            require(EGL14.eglMakeCurrent(display, window, window, context), "EGL current");
            optics = program(fragmentSource(readShader()));
            bloom = program("precision highp float; uniform sampler2D image; void main() {"
                    + "vec2 uv=gl_FragCoord.xy/1536.0; vec2 d=vec2(4.8/1536.0);"
                    + "vec4 blur=texture2D(image,uv)*0.25;"
                    + "blur+=(texture2D(image,uv+vec2(d.x,0.0))+texture2D(image,uv-vec2(d.x,0.0))"
                    + "+texture2D(image,uv+vec2(0.0,d.y))+texture2D(image,uv-vec2(0.0,d.y)))*0.125;"
                    + "blur+=(texture2D(image,uv+d)+texture2D(image,uv-d)"
                    + "+texture2D(image,uv+vec2(d.x,-d.y))+texture2D(image,uv+vec2(-d.x,d.y)))*0.0625;"
                    + "gl_FragColor=clamp(texture2D(image,uv)+blur*vec4(0.11,0.14,0.19,0.20),0.0,1.0);}");
            GLES20.glGenTextures(3, textures, 0);
            upload(0, mark);
            upload(1, words);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[2]);
            textureOptions();
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, SIZE, SIZE, 0,
                    GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
            int[] fb = new int[1];
            GLES20.glGenFramebuffers(1, fb, 0);
            framebuffer = fb[0];
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer);
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                    GLES20.GL_TEXTURE_2D, textures[2], 0);
            require(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE, "Glass target");
            GLES20.glUseProgram(optics);
            GLES20.glUniform1i(location("mark"), 0);
            GLES20.glUniform1i(location("wordmark"), 1);
            GLES20.glUniform4fv(location("spectralSamples[0]"), 24, StartupGlassScene.spectralSamples(), 0);
        }

        private String readShader() {
            try (InputStream input = getResources().openRawResource(R.raw.startup_glass);
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int length;
                while ((length = input.read(buffer)) != -1) output.write(buffer, 0, length);
                return output.toString("UTF-8");
            } catch (Exception error) { throw new IllegalStateException("Glass source", error); }
        }

        void draw(float time) {
            GLES20.glViewport(0, 0, SIZE, SIZE);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer);
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
            GLES20.glClearColor(0, 0, 0, 0);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            GLES20.glUseProgram(optics);
            float extent = scene.apply(time, uniforms);
            for (int i = 0; i < 2; i++) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + i);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[i]);
            }
            int reach = Math.min(SIZE / 2, (int)Math.ceil((extent + 5f) * SIZE / 432f));
            GLES20.glEnable(GLES20.GL_SCISSOR_TEST);
            GLES20.glScissor(SIZE/2-reach, SIZE/2-reach, reach*2, reach*2);
            rectangle(optics);
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            GLES20.glUseProgram(bloom);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[2]);
            GLES20.glUniform1i(GLES20.glGetUniformLocation(bloom, "image"), 0);
            rectangle(bloom);
            require(EGL14.eglSwapBuffers(display, window), "Glass present");
        }

        private int location(String name) {
            Integer found = locations.get(name);
            if (found == null) { found = GLES20.glGetUniformLocation(optics, name); locations.put(name, found); }
            return found;
        }
        private void uniform(String name, float... v) {
            int id = location(name);
            if (v.length == 1) GLES20.glUniform1f(id, v[0]);
            else if (v.length == 2) GLES20.glUniform2f(id, v[0], v[1]);
            else GLES20.glUniform4f(id, v[0], v[1], v[2], v[3]);
        }
        private void upload(int index, Bitmap bitmap) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[index]);
            textureOptions();
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
        }
        private void textureOptions() {
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        }
        private void rectangle(int program) {
            int position = GLES20.glGetAttribLocation(program, "position");
            quad.position(0);
            GLES20.glEnableVertexAttribArray(position);
            GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, quad);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        }
        private int program(String fragment) {
            int vertex = compile(GLES20.GL_VERTEX_SHADER, "attribute vec2 position; void main(){gl_Position=vec4(position,0.0,1.0);}");
            int pixel = compile(GLES20.GL_FRAGMENT_SHADER, fragment);
            int result = GLES20.glCreateProgram();
            GLES20.glAttachShader(result, vertex);
            GLES20.glAttachShader(result, pixel);
            GLES20.glBindAttribLocation(result, 0, "position");
            GLES20.glLinkProgram(result);
            GLES20.glDeleteShader(vertex);
            GLES20.glDeleteShader(pixel);
            int[] linked = new int[1];
            GLES20.glGetProgramiv(result, GLES20.GL_LINK_STATUS, linked, 0);
            if (linked[0] == 0) throw new IllegalStateException(GLES20.glGetProgramInfoLog(result));
            return result;
        }
        private int compile(int type, String source) {
            int shader = GLES20.glCreateShader(type);
            GLES20.glShaderSource(shader, source);
            GLES20.glCompileShader(shader);
            int[] compiled = new int[1];
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0);
            if (compiled[0] == 0) throw new IllegalStateException(GLES20.glGetShaderInfoLog(shader));
            return shader;
        }
        private void require(boolean value, String operation) {
            if (!value) throw new IllegalStateException(operation + " failed");
        }
        void close() {
            if (closed) return;
            closed = true;
            if (display != EGL14.EGL_NO_DISPLAY) {
                GLES20.glDeleteTextures(3, textures, 0);
                GLES20.glDeleteProgram(optics);
                GLES20.glDeleteProgram(bloom);
                GLES20.glDeleteFramebuffers(1, new int[]{framebuffer}, 0);
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, window);
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
                EGL14.eglTerminate(display);
                EGL14.eglReleaseThread();
            }
            if (surface != null) surface.release();
            texture.release();
            thread.quitSafely();
        }
    }
}
