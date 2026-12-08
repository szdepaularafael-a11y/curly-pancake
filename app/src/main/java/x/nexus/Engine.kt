package x.nexus
import android.content.Context
import android.graphics.*
import android.opengl.*
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

private const val VS = """
attribute vec2 a; uniform mat4 m; varying vec2 uv; varying float sx;
void main(){ sx=a.x*.5+.5; uv=(m*vec4(a*.5+.5,0.,1.)).xy; gl_Position=vec4(a,0.,1.); }"""

private const val BODY = """
precision mediump float;
varying vec2 uv; varying float sx; uniform vec2 px; uniform float split; uniform float p[16];
const vec3 W = vec3(.2126,.7152,.0722);
vec3 at(float x,float y){ return texture2D(tex, uv+px*vec2(x,y)).rgb; }
void main(){
  vec3 o = at(0.,0.);
  vec3 blur = (at(1.,0.)+at(-1.,0.)+at(0.,1.)+at(0.,-1.))*.25;
  float edge = length(o-blur);
  vec3 c = mix(o, blur, p[7]/100.*(1.-smoothstep(.02,.12,edge)));
  c += (o-blur)*p[6]/35.*smoothstep(.008,.06,edge);
  float hi = max(c.r,max(c.g,c.b)), lo = min(c.r,min(c.g,c.b));
  float sat = p[0]/100.;
  float skin = step(c.g,c.r)*step(c.b,c.g)*smoothstep(.08,.2,c.r-c.b)*(1.-smoothstep(.45,.65,hi-lo));
  sat = mix(sat, min(sat,1.15), skin*p[15]/100.);
  c = mix(vec3(dot(c,W)), c, sat + p[1]/80.*(1.-clamp(hi-lo,0.,1.)));
  float h = radians(p[4]-35.); vec3 k = vec3(.57735);
  c = c*cos(h) + cross(k,c)*sin(h) + k*dot(k,c)*(1.-cos(h));
  c *= vec3(p[12],p[13],p[14])/100.;
  c += vec3(1.,0.,-1.)*(p[5]-50.)/350.;
  c = ((c-.5)*(p[2]/100.)+.5)*(p[3]/100.);
  vec3 glow = vec3(0.);
  for(int i=0;i<8;i++){ float g=float(i)*.785398;
    glow += max(at(cos(g)*6.,sin(g)*6.)-.6, 0.) + max(at(cos(g)*14.,sin(g)*14.)-.6, 0.); }
  c += glow*p[8]/400.;
  c *= 1.-p[9]/100.*smoothstep(.25,.75,distance(uv,vec2(.5)));
  c += (fract(sin(dot(uv,vec2(12.9898,78.233)))*43758.5453)-.5)*p[10]/350.;
  c *= 1.-p[11]/250.*step(.5,fract(gl_FragCoord.y/4.));
  vec3 r = sx < split ? o : clamp(c,0.,1.);
  if(split>.005 && abs(sx-split)<.003) r = vec3(1.);
  gl_FragColor = vec4(r,1.);
}"""

class Engine(context: Context, private val ready: (Surface) -> Unit, private val failed: (String) -> Unit) :
  GLSurfaceView(context), GLSurfaceView.Renderer {
  val values = FloatArray(16)
  @Volatile var split = 0f
  @Volatile private var video = false
  @Volatile private var image: Bitmap? = null
  @Volatile private var dirty = false
  @Volatile private var mw = 16
  @Volatile private var mh = 9
  private var p2d = 0; private var pext = 0; private var t2d = 0; private var text = 0
  private var vw = 1; private var vh = 1
  private var st: SurfaceTexture? = null
  private val matrix = FloatArray(16)
  private val quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer()
    .apply { put(floatArrayOf(-1f,-1f, 1f,-1f, -1f,1f, 1f,1f)); position(0) }

  init { setEGLContextClientVersion(2); preserveEGLContextOnPause = true; setRenderer(this); renderMode = RENDERMODE_WHEN_DIRTY }

  fun photo(b: Bitmap) { video = false; image = b; mw = b.width; mh = b.height; dirty = true; requestRender() }
  fun movie() { video = true; requestRender() }
  fun size(w: Int, h: Int) { if (w > 0 && h > 0) { mw = w; mh = h; requestRender() } }

  private fun program(fs: String): Int {
    val id = GLES20.glCreateProgram()
    for ((type, code) in listOf(GLES20.GL_VERTEX_SHADER to VS, GLES20.GL_FRAGMENT_SHADER to fs)) {
      val s = GLES20.glCreateShader(type)
      GLES20.glShaderSource(s, code); GLES20.glCompileShader(s)
      val ok = IntArray(1); GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
      if (ok[0] == 0) { val log = GLES20.glGetShaderInfoLog(s); post { failed(log) } }
      GLES20.glAttachShader(id, s)
    }
    GLES20.glLinkProgram(id); return id
  }

  private fun texture(target: Int): Int {
    val t = IntArray(1); GLES20.glGenTextures(1, t, 0); GLES20.glBindTexture(target, t[0])
    for (f in intArrayOf(GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER)) GLES20.glTexParameteri(target, f, GLES20.GL_LINEAR)
    for (w in intArrayOf(GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T)) GLES20.glTexParameteri(target, w, GLES20.GL_CLAMP_TO_EDGE)
    return t[0]
  }

  override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
    p2d = program("precision mediump float;\nuniform sampler2D tex;\n$BODY")
    pext = program("#extension GL_OES_EGL_image_external : require\nprecision mediump float;\nuniform samplerExternalOES tex;\n$BODY")
    t2d = texture(GLES20.GL_TEXTURE_2D)
    text = texture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
    val s = SurfaceTexture(text); s.setOnFrameAvailableListener { requestRender() }; st = s
    val surface = Surface(s); post { ready(surface) }
    dirty = true
  }

  override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) { vw = width; vh = height }

  override fun onDrawFrame(gl: GL10?) {
    GLES20.glViewport(0, 0, vw, vh); GLES20.glClearColor(.03f, .027f, .05f, 1f); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
    val program = if (video) pext else p2d
    GLES20.glUseProgram(program)
    if (video) {
      st?.updateTexImage(); st?.getTransformMatrix(matrix)
      GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, text)
    } else {
      val b = image ?: return
      GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t2d)
      if (dirty) { GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0); dirty = false }
      android.opengl.Matrix.setIdentityM(matrix, 0)
      android.opengl.Matrix.translateM(matrix, 0, 0f, 1f, 0f)
      android.opengl.Matrix.scaleM(matrix, 0, 1f, -1f, 1f)
    }
    val scale = minOf(vw.toFloat() / mw, vh.toFloat() / mh)
    val w = (mw * scale).toInt(); val h = (mh * scale).toInt()
    GLES20.glViewport((vw - w) / 2, (vh - h) / 2, w, h)
    fun u(n: String) = GLES20.glGetUniformLocation(program, n)
    GLES20.glUniformMatrix4fv(u("m"), 1, false, matrix, 0)
    GLES20.glUniform2f(u("px"), 1f / mw, 1f / mh)
    GLES20.glUniform1f(u("split"), split)
    GLES20.glUniform1fv(u("p"), 16, values, 0)
    val a = GLES20.glGetAttribLocation(program, "a")
    GLES20.glEnableVertexAttribArray(a)
    GLES20.glVertexAttribPointer(a, 2, GLES20.GL_FLOAT, false, 0, quad)
    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
  }
}
