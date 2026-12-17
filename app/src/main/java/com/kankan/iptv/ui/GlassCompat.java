package com.kankan.iptv.ui;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import com.kankan.iptv.R;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;

/** Worker-thread optical renderer for systems without RuntimeShader. No player surface is changed. */
final class GlassCompat {
    static final class Panel {
        final RectF image;
        final int width, height;
        final float density, radius, lightX, lightY;
        final boolean regular, balanced;

        Panel(RectF image, int width, int height, float density, float lightX, float lightY, boolean regular, boolean balanced) {
            this.image = image; this.width = width; this.height = height;
            this.density = density; this.lightX = lightX; this.lightY = lightY;
            this.regular = regular; this.balanced = balanced;
            radius = Math.min(28 * density, height / 2f);
        }
    }

    static final class Frame {
        final Bitmap bitmap;
        final Rect[] tiles;
        Frame(Bitmap bitmap, Rect[] tiles) { this.bitmap = bitmap; this.tiles = tiles; }
    }

    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLSurface surface = EGL14.EGL_NO_SURFACE;
    private final FloatBuffer quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().put(new float[]{-1, -1, 1, -1, -1, 1, 1, 1});
    private int program, inputTexture, outputTexture, framebuffer, maxTexture;
    private int outputWidth, outputHeight;
    private ByteBuffer pixels;
    private Bitmap source;

    GlassCompat(Resources resources) {
        try {
            initialize();
            String agsl;
            try (InputStream in = resources.openRawResource(R.raw.liquidglass_effect);
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096]; int count;
                while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                agsl = out.toString("UTF-8");
            }
            int vertex = compile(GLES20.GL_VERTEX_SHADER,
                    "attribute vec2 position; uniform vec2 size; varying vec2 glassCoord;"
                    + "void main(){glassCoord=(position*.5+.5)*size;gl_Position=vec4(position,0.,1.);}");
            int fragment = compile(GLES20.GL_FRAGMENT_SHADER, shaderSource(agsl));
            program = GLES20.glCreateProgram();
            GLES20.glAttachShader(program, vertex); GLES20.glAttachShader(program, fragment);
            GLES20.glLinkProgram(program);
            GLES20.glDeleteShader(vertex); GLES20.glDeleteShader(fragment);
            int[] status = new int[1]; GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0);
            if (status[0] == 0) throw new IllegalStateException(GLES20.glGetProgramInfoLog(program));
            int[] textures = new int[2]; GLES20.glGenTextures(2, textures, 0);
            inputTexture = textures[0]; outputTexture = textures[1];
            for (int texture : textures) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            }
            int[] ids = new int[1]; GLES20.glGenFramebuffers(1, ids, 0); framebuffer = ids[0];
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, ids, 0); maxTexture = ids[0];
            GLES20.glUseProgram(program);
            quad.position(0);
            int position = GLES20.glGetAttribLocation(program, "position");
            GLES20.glEnableVertexAttribArray(position);
            GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, quad);
            GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "content"), 0);
            uniform("offset", 0, 0); uniform("depthEffect", .3f); uniform("chromaticAberration", .045f);
            uniform("contrast", 0); uniform("whitePoint", 0); uniform("chromaMultiplier", 1);
            uniform("tintColor", .06f, .08f, .11f); uniform("tintAlpha", 0);
            checkError();
        } catch (Exception error) {
            release();
            throw new IllegalStateException("Cannot initialize compatibility optics", error);
        }
    }

    // Reuse the shipped, attributed optical implementation so old/new Android share the same material.
    static String shaderSource(String agsl) {
        String source = agsl.replace("uniform shader content;", "uniform sampler2D content;")
                .replace("uniform shader previousContent;", "")
                .replace("uniform float frameBlend;", "")
                .replace("return mix(previousContent.eval(p), content.eval(p), frameBlend);",
                        "return texture2D(content, (p-sourceBounds.xy)/(sourceBounds.zw-sourceBounds.xy));")
                .replace("half4 main(float2 coord)", "half4 shadeGlass(float2 coord)")
                .replace("float2", "vec2").replace("float3", "vec3").replace("float4", "vec4")
                .replace("half3", "vec3").replace("half4", "vec4");
        if (source.contains(".eval(") || !source.contains("vec4 shadeGlass(vec2 coord)"))
            throw new IllegalArgumentException("Unsupported optical shader source");
        return "precision highp float; varying vec2 glassCoord;\n"
                + "vec3 toLinearSrgb(vec3 c){return mix(c/12.92,pow((c+.055)/1.055,vec3(2.4)),step(vec3(.04045),c));}\n"
                + "vec3 fromLinearSrgb(vec3 c){return mix(c*12.92,1.055*pow(max(c,vec3(0.)),vec3(1./2.4))-.055,step(vec3(.0031308),c));}\n"
                + source + "\nvoid main(){vec2 center=glassCoord-size*.5;"
                + "float sd=sdRoundedRect(center,size*.5,radiusAt(center,cornerRadii));"
                + "float alpha=1.-smoothstep(-pixelDensity*.4,pixelDensity*.4,sd);"
                + "if(alpha<=0.){gl_FragColor=vec4(0.);return;}"
                + "vec4 color=shadeGlass(glassCoord);gl_FragColor=vec4(color.rgb*alpha,alpha);}\n";
    }

    Frame render(Bitmap bitmap, List<Panel> panels) {
        int widest = 1, totalHeight = 0;
        for (Panel panel : panels) { widest = Math.max(widest, panel.width); totalHeight += panel.height + 2; }
        float scale = Math.min(1f, Math.min((float) Math.min(1280, maxTexture) / widest,
                (float) Math.min(1920, maxTexture) / Math.max(1, totalHeight)));
        Rect[] tiles = new Rect[panels.size()];
        int width = 1, height = 0;
        for (int i = 0; i < panels.size(); i++) {
            Panel panel = panels.get(i);
            int w = Math.max(1, (int) (panel.width * scale));
            int h = Math.max(1, (int) (panel.height * scale));
            tiles[i] = new Rect(0, height, w, height + h);
            width = Math.max(width, w); height += h + 1;
        }
        height = Math.max(1, height);
        if (width > maxTexture || height > maxTexture) throw new IllegalStateException("Optical atlas exceeds GPU limit");
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, inputTexture);
        if (source != bitmap) { GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0); source = bitmap; }
        if (outputWidth != width || outputHeight != height) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, outputTexture);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0,
                    GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
            outputWidth = width; outputHeight = height;
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, inputTexture);
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D, outputTexture, 0);
        if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE)
            throw new IllegalStateException("Incomplete optical framebuffer");
        GLES20.glClearColor(0, 0, 0, 0); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        for (int i = 0; i < panels.size(); i++) {
            Panel panel = panels.get(i); Rect tile = tiles[i];
            // Logical top is GL's bottom: readback rows then have Android bitmap orientation directly.
            GLES20.glViewport(tile.left, tile.top, tile.width(), tile.height());
            uniform("size", panel.width, panel.height);
            uniform("sourceBounds", panel.image.left, panel.image.top, panel.image.right, panel.image.bottom);
            uniform("cornerRadii", panel.radius, panel.radius, panel.radius, panel.radius);
            uniform("pixelDensity", panel.density);
            uniform("blurRadius", .75f * panel.density);
            uniform("interiorBlurRadius", (panel.regular ? 5f : .75f) * panel.density);
            uniform("regularStrength", panel.regular ? 1 : 0);
            float effectiveLightY = panel.balanced ? panel.height * .5f
                    : Float.isNaN(panel.lightY) ? panel.height * -.7f : panel.lightY;
            uniform("lightPosition", panel.lightX, effectiveLightY);
            float edge = Math.min(panel.radius * .8f, Math.min(panel.width, panel.height) * .24f);
            uniform("refractionHeight", edge); uniform("refractionAmount", -edge * 1.65f);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        }
        int bytes = width * height * 4;
        if (pixels == null || pixels.capacity() < bytes) pixels = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
        pixels.position(0);
        GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels);
        checkError();
        Bitmap output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        pixels.position(0); output.copyPixelsFromBuffer(pixels);
        return new Frame(output, tiles);
    }

    private void initialize() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] version = new int[2];
        if (display == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display, version, 0, version, 1))
            throw new IllegalStateException("EGL display unavailable");
        int[] attributes = {EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE};
        EGLConfig[] configs = new EGLConfig[1]; int[] count = new int[1];
        if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) || count[0] == 0)
            throw new IllegalStateException("EGL configuration unavailable");
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        surface = EGL14.eglCreatePbufferSurface(display, configs[0],
                new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        if (context == EGL14.EGL_NO_CONTEXT || surface == EGL14.EGL_NO_SURFACE
                || !EGL14.eglMakeCurrent(display, surface, surface, context))
            throw new IllegalStateException("EGL context unavailable");
    }

    private static int compile(int type, String source) {
        int shader = GLES20.glCreateShader(type); GLES20.glShaderSource(shader, source); GLES20.glCompileShader(shader);
        int[] status = new int[1]; GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
        if (status[0] == 0) {
            String message = GLES20.glGetShaderInfoLog(shader); GLES20.glDeleteShader(shader);
            throw new IllegalStateException(message);
        }
        return shader;
    }

    private void uniform(String name, float... values) {
        int location = GLES20.glGetUniformLocation(program, name);
        switch (values.length) {
            case 1: GLES20.glUniform1f(location, values[0]); break;
            case 2: GLES20.glUniform2f(location, values[0], values[1]); break;
            case 3: GLES20.glUniform3f(location, values[0], values[1], values[2]); break;
            case 4: GLES20.glUniform4f(location, values[0], values[1], values[2], values[3]); break;
            default: throw new IllegalArgumentException("Invalid optical uniform");
        }
    }

    private static void checkError() {
        int error = GLES20.glGetError();
        if (error != GLES20.GL_NO_ERROR) throw new IllegalStateException("Optical GL error " + error);
    }

    void clear() { source = null; }

    void release() {
        if (display != EGL14.EGL_NO_DISPLAY) {
            if (context != EGL14.EGL_NO_CONTEXT) {
                GLES20.glDeleteProgram(program);
                GLES20.glDeleteTextures(2, new int[]{inputTexture, outputTexture}, 0);
                GLES20.glDeleteFramebuffers(1, new int[]{framebuffer}, 0);
            }
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface);
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
            EGL14.eglTerminate(display);
            EGL14.eglReleaseThread();
        }
        display = EGL14.EGL_NO_DISPLAY; context = EGL14.EGL_NO_CONTEXT; surface = EGL14.EGL_NO_SURFACE;
        source = null; pixels = null;
    }
}
