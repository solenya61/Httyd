package com.example.game.engine

import android.opengl.GLES20
import android.util.Log

class ShaderProgram(vertexSrc: String, fragmentSrc: String, label: String) {
  val id: Int

  init {
    val vs = compile(GLES20.GL_VERTEX_SHADER, vertexSrc, "$label.vert")
    val fs = compile(GLES20.GL_FRAGMENT_SHADER, fragmentSrc, "$label.frag")
    val prog = GLES20.glCreateProgram()
    GLES20.glAttachShader(prog, vs)
    GLES20.glAttachShader(prog, fs)
    GLES20.glLinkProgram(prog)
    val linkStatus = IntArray(1)
    GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
    if (linkStatus[0] == 0) {
      val log = GLES20.glGetProgramInfoLog(prog)
      Log.e("ShaderLibrary", "Link error in $label: $log")
      GLES20.glDeleteProgram(prog)
      id = 0
    } else {
      id = prog
    }
    GLES20.glDeleteShader(vs)
    GLES20.glDeleteShader(fs)
  }

  private fun compile(type: Int, src: String, label: String): Int {
    val shader = GLES20.glCreateShader(type)
    GLES20.glShaderSource(shader, src)
    GLES20.glCompileShader(shader)
    val status = IntArray(1)
    GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
    if (status[0] == 0) {
      val log = GLES20.glGetShaderInfoLog(shader)
      Log.e("ShaderLibrary", "Compile error in $label: $log")
    }
    return shader
  }

  fun use() = GLES20.glUseProgram(id)
  fun attrib(name: String): Int = GLES20.glGetAttribLocation(id, name)
  fun uniform(name: String): Int = GLES20.glGetUniformLocation(id, name)
}

object ShaderLibrary {
  // 1) Atmospheric Sky Dome with volumetric-feeling procedural clouds, sun glare, stars
  const val SKY_VERT = """
    uniform mat4 uVPNoTrans;
    attribute vec3 aPos;
    varying vec3 vDir;
    void main() {
      vDir = aPos;
      vec4 clip = uVPNoTrans * vec4(aPos, 1.0);
      gl_Position = clip.xyww;
    }
  """

  const val SKY_FRAG = """
    precision mediump float;
    varying vec3 vDir;
    uniform float uTime;
    uniform vec3 uSunDir;
    uniform vec3 uSkyZenith;
    uniform vec3 uSkyMid;
    uniform vec3 uSkyHorizon;
    uniform vec3 uSunColor;
    uniform vec3 uSunGlowColor;
    uniform vec3 uCloudLit;
    uniform vec3 uCloudShadow;
    uniform float uStarIntensity;

    float hash(vec2 p) {
      return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
    }

    float noise(vec2 p) {
      vec2 i = floor(p);
      vec2 f = fract(p);
      f = f * f * (3.0 - 2.0 * f);
      return mix(
        mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x),
        mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x),
        f.y
      );
    }

    float fbm(vec2 p) {
      float v = 0.0;
      float a = 0.5;
      for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = p * 2.04 + vec2(17.3, 9.2);
        a *= 0.5;
      }
      return v;
    }

    void main() {
      vec3 d = normalize(vDir);
      float h = clamp(d.y, 0.0, 1.0);

      // Rich 3-band atmospheric sky gradient
      vec3 col = mix(uSkyHorizon, uSkyMid, smoothstep(0.0, 0.28, h));
      col = mix(col, uSkyZenith, smoothstep(0.22, 0.85, h));

      // Warm Mie scattering glow around sun direction
      float sunDot = max(dot(d, normalize(uSunDir)), 0.0001);
      float horizonGlow = pow(max(1.0 - h, 0.0001), 3.2) * (0.35 + 0.65 * pow(sunDot, 2.2));
      col += uSunGlowColor * horizonGlow * 0.55;

      // Crisp solar disc + wide soft halo
      float halo = pow(sunDot, 10.0) * 0.45 + pow(sunDot, 64.0) * 0.65;
      float disc = smoothstep(0.9980, 0.9994, sunDot);
      col += uSunGlowColor * halo;
      col += uSunColor * disc * 1.6;

      // Below horizon mirrors warm mist smoothly
      if (d.y < 0.0) {
        col = mix(uSkyHorizon, uSkyZenith * 0.35, clamp(-d.y * 4.0, 0.0, 1.0));
      }

      // Twinkling dusk/night stars
      if (uStarIntensity > 0.01 && d.y > 0.04) {
        vec2 starUv = d.xz / (d.y + 0.25) * 42.0;
        vec2 cell = floor(starUv);
        vec2 fracUv = fract(starUv) - 0.5;
        float r = hash(cell);
        if (r > 0.945) {
          float twinkle = 0.65 + 0.35 * sin(uTime * 2.4 + r * 80.0);
          float star = smoothstep(0.18, 0.02, length(fracUv)) * twinkle;
          col += vec3(0.92, 0.95, 1.0) * star * uStarIntensity * smoothstep(0.04, 0.28, d.y);
        }
      }

      // Layered shader-pack drifting clouds
      if (d.y > 0.035) {
        vec2 cloudUv = d.xz / (d.y + 0.16) * 0.68 + vec2(uTime * 0.010, uTime * 0.004);
        float c1 = fbm(cloudUv * 1.4);
        float c2 = fbm(cloudUv * 2.8 - vec2(uTime * 0.006, 0.0));
        float density = smoothstep(0.46, 0.78, c1 * 0.72 + c2 * 0.28);
        float cloudFade = smoothstep(0.035, 0.22, d.y);
        float sunLight = clamp(pow(sunDot, 2.0) * 0.8 + (c1 - 0.45) * 0.7, 0.0, 1.0);
        vec3 cloudCol = mix(uCloudShadow, uCloudLit, sunLight);
        cloudCol += uSunGlowColor * pow(sunDot, 5.0) * 0.45 * (1.0 - density * 0.5);
        col = mix(col, cloudCol, density * cloudFade * 0.78);
      }

      // Subtle filmic tone curve
      col = col / (col + vec3(0.85)) * 1.55;
      gl_FragColor = vec4(col, 1.0);
    }
  """

  // 2) Cinematic Terrain, Arch, Cave & Prop Shader (BSL/Complementary dual-tone lighting)
  const val WORLD_VERT = """
    uniform mat4 uMVP;
    uniform mat4 uModel;
    attribute vec3 aPos;
    attribute vec3 aNormal;
    attribute vec4 aColor;
    varying vec3 vWorldPos;
    varying vec3 vNormal;
    varying vec4 vColor;
    void main() {
      vec4 wp = uModel * vec4(aPos, 1.0);
      vWorldPos = wp.xyz;
      vNormal = normalize(vec3(uModel * vec4(aNormal, 0.0)));
      vColor = aColor;
      gl_Position = uMVP * wp;
    }
  """

  const val WORLD_FRAG = """
    precision mediump float;
    varying vec3 vWorldPos;
    varying vec3 vNormal;
    varying vec4 vColor;

    uniform float uTime;
    uniform vec3 uCamPos;
    uniform vec3 uSunDir;
    uniform vec3 uSunColor;
    uniform vec3 uSunGlowColor;
    uniform vec3 uAmbientSky;
    uniform vec3 uAmbientGround;
    uniform vec3 uRimColor;
    uniform vec3 uFogColor;
    uniform float uFogDensity;
    uniform vec3 uPointLightPos;
    uniform vec3 uPointLightColor;
    uniform float uPointLightIntensity;
    uniform float uEmissiveBoost;
    uniform vec3 uColorTint;
    uniform float uDetailMode;
    uniform sampler2D uTexRock;
    uniform sampler2D uTexMoss;
    uniform sampler2D uTexWood;

    // Lightweight world-space tri-planar sampling for GLSL ES 1.00
    vec3 sampleTriPlanar(sampler2D tex, vec3 p, vec3 blendW, float scale) {
      vec3 tx = texture2D(tex, p.zy * scale).rgb;
      vec3 ty = texture2D(tex, p.xz * scale).rgb;
      vec3 tz = texture2D(tex, p.xy * scale).rgb;
      return tx * blendW.x + ty * blendW.y + tz * blendW.z;
    }

    // Soft drifting cloud shadow pattern projected onto the archipelago
    float cloudShadowAt(vec2 xz, float t) {
      vec2 p = xz * 0.0085 + vec2(t * 0.018, t * 0.007);
      float s1 = sin(p.x * 2.1 + cos(p.y * 1.7 + t * 0.04)) * 0.5 + 0.5;
      float s2 = sin(p.y * 2.8 - p.x * 1.5 + t * 0.03) * 0.5 + 0.5;
      float s3 = cos((p.x + p.y) * 1.35 - t * 0.025) * 0.5 + 0.5;
      float c = s1 * 0.45 + s2 * 0.35 + s3 * 0.20;
      return smoothstep(0.56, 0.86, c);
    }

    void main() {
      vec3 n = normalize(vNormal);
      vec3 viewVec = uCamPos - vWorldPos;
      float dist = length(viewVec);
      vec3 v = viewVec / max(dist, 0.0001);
      vec3 l = normalize(uSunDir);

      // Emissive marker stored in alpha < 0.99
      float isEmissive = smoothstep(0.98, 0.70, vColor.a);

      vec3 tintedBase = vColor.rgb * uColorTint;
      float microContrast = 1.0;

      // World-space tri-planar rock, moss, and timber detail blending (uniform-only branches for safe ES 1.00 mipmaps)
      if (uDetailMode > 0.5) {
        float detailFade = (1.0 - smoothstep(160.0, 460.0, dist)) * (1.0 - isEmissive);
        vec3 blendW = abs(n);
        blendW = blendW * blendW * blendW;
        blendW /= max(blendW.x + blendW.y + blendW.z, 0.0001);

        // Sample rock and moss with anti-repetition world scales
        vec3 rockTex = sampleTriPlanar(uTexRock, vWorldPos, blendW, 0.034);
        vec3 mossTex = sampleTriPlanar(uTexMoss, vWorldPos, blendW, 0.048);

        // Detect color zones cleanly from vertex albedo & slope normal
        float baseLuma = dot(vColor.rgb, vec3(0.299, 0.587, 0.114));
        float maxC = max(vColor.r, max(vColor.g, vColor.b));
        float minC = min(vColor.r, min(vColor.g, vColor.b));
        float sat = maxC - minC;

        float snowMask = smoothstep(0.56, 0.74, baseLuma) * (1.0 - smoothstep(0.14, 0.28, sat));
        float greenDominance = smoothstep(0.01, 0.11, vColor.g - max(vColor.r, vColor.b) * 0.88);
        float slopeMoss = smoothstep(0.45, 0.78, n.y);
        float mossMask = clamp(greenDominance * 0.85 + slopeMoss * 0.55, 0.0, 1.0) * (1.0 - snowMask);

        vec3 texRgb = mix(rockTex, mossTex, mossMask);
        float texStrength = mix(0.66, 0.54, mossMask);

        // Props pass (mode ~2.0) detects warm brown timber houses, roofs & piers
        if (uDetailMode > 1.5) {
          float warmBrown = smoothstep(0.06, 0.18, vColor.r - vColor.b)
            * smoothstep(-0.02, 0.10, vColor.r - vColor.g)
            * (1.0 - smoothstep(0.56, 0.78, vColor.r))
            * (1.0 - greenDominance)
            * (1.0 - snowMask);
          vec3 woodTex = sampleTriPlanar(uTexWood, vWorldPos, blendW, 0.095);
          texRgb = mix(texRgb, woodTex, warmBrown);
          texStrength = mix(texStrength, 0.72, warmBrown);
        }

        // Normalize darker PBR-style textures into crisp micro-detail without darkening scene
        float texLuma = dot(texRgb, vec3(0.299, 0.587, 0.114));
        float detailFactor = clamp(texLuma * 2.15 + 0.38, 0.48, 1.52);
        float snowGrain = clamp(0.86 + texLuma * 0.42, 0.84, 1.12);
        float finalDetail = mix(detailFactor, snowGrain, snowMask);

        // Gentle natural color inflection + tactile surface relief
        vec3 naturalTint = mix(vec3(1.0), texRgb * 1.95 + vec3(0.28), 0.24 * (1.0 - snowMask));
        tintedBase = mix(tintedBase, tintedBase * finalDetail * naturalTint, texStrength * detailFade);
        microContrast = mix(1.0, detailFactor, texStrength * detailFade * 0.45);
      }

      // Subtle height-based ambient occlusion & wet rock darkening near waterline
      float shoreWet = smoothstep(6.2, 0.0, vWorldPos.y) * (1.0 - isEmissive);
      vec3 albedo = mix(tintedBase, tintedBase * 0.68, shoreWet * 0.68);

      // Dual-tone hemisphere ambient (cool indigo shadows + warm sky bounce)
      float hemi = n.y * 0.5 + 0.5;
      vec3 ambient = mix(uAmbientGround, uAmbientSky, hemi);

      // Wrapped sunlit diffuse + soft drifting cloud shadows
      float ndl = dot(n, l);
      float diff = max(ndl * 0.78 + 0.22, 0.0);
      float hardSun = max(ndl, 0.0);
      float cShadow = 1.0;
      if (uDetailMode > 0.5) {
        cShadow = 1.0 - cloudShadowAt(vWorldPos.xz, uTime) * 0.34 * smoothstep(2.0, 22.0, vWorldPos.y + 4.0);
      }
      vec3 sunLit = uSunColor * (diff * 0.64 + hardSun * 0.56) * cShadow;

      // Warm backlit subsurface/rim shimmer
      float rim = pow(max(1.0 - max(dot(n, v), 0.0), 0.0001), 3.0);
      float sunBack = pow(max(dot(-v, l), 0.0001), 2.5);
      vec3 rimLight = uRimColor * rim * (0.28 + 0.48 * sunBack) * (0.65 + 0.35 * cShadow);

      // Glossy specular glint on dragon scales, wet shoreline basalt & sun-lit ridges
      vec3 h = normalize(l + v);
      float wetSpecBoost = shoreWet * 0.22;
      float specPow = uEmissiveBoost > 0.0 ? 28.0 : mix(22.0, 42.0, shoreWet);
      float spec = pow(max(dot(n, h), 0.0001), specPow) * (uEmissiveBoost > 0.0 ? 0.36 : (0.08 + wetSpecBoost) * microContrast);
      vec3 specCol = uSunColor * spec * cShadow;

      // Dynamic warm/teal point light (plasma breath / cave crystal glow)
      vec3 pVec = uPointLightPos - vWorldPos;
      float pDist = length(pVec);
      float pAtten = uPointLightIntensity / (1.0 + pDist * pDist * 0.0028);
      float pDiff = max(dot(n, pVec / max(pDist, 0.001)) * 0.7 + 0.3, 0.0);
      vec3 pointLit = uPointLightColor * pDiff * pAtten;

      vec3 emissive = vColor.rgb * uColorTint * (isEmissive * 1.80 + uEmissiveBoost * isEmissive);

      vec3 col = albedo * (ambient + sunLit + pointLit) + rimLight + specCol + emissive;

      // Height-aware aerial perspective fog tinted toward sun glow
      float heightFactor = exp(-max(vWorldPos.y - 4.0, 0.0) * 0.011);
      float fogDistTerm = max(dist * uFogDensity * (0.72 + 0.55 * heightFactor), 0.0001);
      float fogAmt = 1.0 - exp(-pow(fogDistTerm, 1.45));
      fogAmt = clamp(fogAmt, 0.0, 0.94);
      float fogSunScatter = pow(max(dot(-v, l), 0.0001), 3.0);
      vec3 finalFog = mix(uFogColor, uSunGlowColor, fogSunScatter * 0.42);
      col = mix(col, finalFog, fogAmt);

      // Soft filmic tone curve
      col = col / (col + vec3(0.95)) * 1.50;
      gl_FragColor = vec4(col, 1.0);
    }
  """

  // 3) Animated Reflective Ocean Shader (Fresnel, Wave Normals, Caustic Shimmer, Sun Trail, Foam)
  const val WATER_VERT = """
    uniform mat4 uMVP;
    uniform float uTime;
    uniform vec3 uCamCenter;
    attribute vec2 aGridPos;
    varying vec3 vWorldPos;
    varying float vWaveH;

    void main() {
      vec2 worldXZ = aGridPos + uCamCenter.xz;
      float w1 = sin(worldXZ.x * 0.09 + uTime * 1.35) * cos(worldXZ.y * 0.08 + uTime * 1.1);
      float w2 = sin(worldXZ.x * 0.19 - worldXZ.y * 0.16 + uTime * 1.9) * 0.45;
      float h = (w1 + w2) * 0.65;
      vec3 wp = vec3(worldXZ.x, h, worldXZ.y);
      vWorldPos = wp;
      vWaveH = h;
      gl_Position = uMVP * vec4(wp, 1.0);
    }
  """

  const val WATER_FRAG = """
    precision mediump float;
    varying vec3 vWorldPos;
    varying float vWaveH;

    uniform float uTime;
    uniform vec3 uCamPos;
    uniform vec3 uSunDir;
    uniform vec3 uSunColor;
    uniform vec3 uSunGlowColor;
    uniform vec3 uSkyHorizon;
    uniform vec3 uSkyZenith;
    uniform vec3 uWaterDeep;
    uniform vec3 uWaterShallow;
    uniform vec3 uWaterFoam;
    uniform vec3 uFogColor;
    uniform float uFogDensity;
    uniform vec3 uPointLightPos;
    uniform vec3 uPointLightColor;
    uniform float uPointLightIntensity;

    void main() {
      vec2 p = vWorldPos.xz;
      // Analytical layered wave normal with fine capillary ripples
      float dx = cos(p.x * 0.09 + uTime * 1.35) * cos(p.y * 0.08 + uTime * 1.1) * 0.11
               + cos(p.x * 0.24 - p.y * 0.19 + uTime * 2.1) * 0.09
               + sin(p.x * 0.55 + p.y * 0.42 - uTime * 2.8) * 0.045
               + cos(p.x * 1.05 - p.y * 0.85 + uTime * 3.4) * 0.022;
      float dz = -sin(p.x * 0.09 + uTime * 1.35) * sin(p.y * 0.08 + uTime * 1.1) * 0.10
               - cos(p.x * 0.24 - p.y * 0.19 + uTime * 2.1) * 0.07
               + cos(p.x * 0.47 - p.y * 0.51 + uTime * 2.6) * 0.045
               - sin(p.x * 0.92 + p.y * 1.10 - uTime * 3.1) * 0.022;
      vec3 n = normalize(vec3(-dx, 1.0, -dz));

      vec3 viewVec = uCamPos - vWorldPos;
      float dist = length(viewVec);
      vec3 v = viewVec / max(dist, 0.0001);
      vec3 l = normalize(uSunDir);

      // Fresnel sky reflection
      float ndv = max(dot(n, v), 0.0);
      float fresnel = pow(max(1.0 - ndv, 0.0001), 3.4);
      vec3 refl = reflect(-v, n);
      vec3 skyRefl = mix(uSkyHorizon, uSkyZenith, smoothstep(0.0, 0.65, max(refl.y, 0.0)));

      // Emerald shallow shimmer + animated underwater caustic ribbons
      float caustic1 = sin(p.x * 0.34 + sin(p.y * 0.29 + uTime * 1.1) + uTime * 0.9);
      float caustic2 = cos(p.y * 0.31 - cos(p.x * 0.27 - uTime * 0.8) - uTime * 1.05);
      float caustic = pow(max(caustic1 * caustic2 * 0.5 + 0.5, 0.0001), 3.2);
      float nearFade = 1.0 - smoothstep(140.0, 380.0, dist);
      float crest = smoothstep(-0.38, 0.78, vWaveH);
      vec3 waterCol = mix(uWaterDeep, uWaterShallow, crest * 0.66 + caustic * 0.28 * nearFade);
      waterCol += uWaterShallow * caustic * 0.22 * nearFade * max(dot(vec3(0.0, 1.0, 0.0), l), 0.15);

      vec3 col = mix(waterCol, skyRefl, fresnel * 0.80 + 0.10);

      // Sparkling sun path (BSL-like specular shimmer)
      vec3 h = normalize(l + v);
      float ndh = max(dot(n, h), 0.0001);
      float specBroad = pow(ndh, 34.0) * 0.78;
      float specSharp = pow(ndh, 200.0) * 2.25;
      col += uSunGlowColor * specBroad + uSunColor * specSharp;

      // Dual-frequency dynamic foam lacing on wave crests
      float sparkle = sin(p.x * 0.44 + uTime * 1.45) * cos(p.y * 0.39 - uTime * 1.15);
      float lace = sin(p.x * 1.18 - p.y * 0.96 + uTime * 2.2) * 0.5 + 0.5;
      float foam = smoothstep(0.62, 0.98, vWaveH + sparkle * 0.24) * (0.65 + 0.35 * lace);
      col = mix(col, uWaterFoam, foam * 0.34);

      // Point light reflection on water (plasma breath / lighthouse)
      vec3 pVec = uPointLightPos - vWorldPos;
      float pDist = length(pVec);
      float pGlow = uPointLightIntensity / (1.0 + pDist * pDist * 0.003);
      col += uPointLightColor * pGlow * (0.4 + 0.6 * max(dot(n, normalize(pVec)), 0.0));

      // Horizon atmospheric fog
      float fogAmt = 1.0 - exp(-pow(max(dist * uFogDensity * 1.1, 0.0001), 1.4));
      fogAmt = clamp(fogAmt, 0.0, 0.98);
      float fogSunScatter = pow(max(dot(-v, l), 0.0001), 3.0);
      vec3 finalFog = mix(uFogColor, uSunGlowColor, fogSunScatter * 0.45);
      col = mix(col, finalFog, fogAmt);

      col = col / (col + vec3(0.95)) * 1.50;
      gl_FragColor = vec4(col, 1.0);
    }
  """

  // 4) Soft Radial Particle & Glow Shader (Smoke, Embers, Sea Spray, Plasma Bolts, Wind)
  const val PARTICLE_VERT = """
    uniform mat4 uVP;
    attribute vec3 aPos;
    attribute float aSize;
    attribute vec4 aColor;
    varying vec4 vColor;
    void main() {
      vec4 clip = uVP * vec4(aPos, 1.0);
      gl_Position = clip;
      gl_PointSize = clamp(aSize / max(clip.w, 1.0), 2.0, 128.0);
      vColor = aColor;
    }
  """

  const val PARTICLE_FRAG = """
    precision mediump float;
    varying vec4 vColor;
    void main() {
      vec2 c = gl_PointCoord - vec2(0.5);
      float r = length(c) * 2.0;
      if (r > 1.0) discard;
      float alpha = pow(max(1.0 - r, 0.0001), 1.9) * vColor.a;
      gl_FragColor = vec4(vColor.rgb, alpha);
    }
  """

  // 5) Textured GLB Model Shader (Characters, Villages, Animated Dragons) matching Skarvik lighting
  const val TEXTURED_MODEL_VERT = """
    uniform mat4 uMVP;
    uniform mat4 uModel;
    attribute vec3 aPos;
    attribute vec3 aNormal;
    attribute vec2 aUv;
    varying vec3 vWorldPos;
    varying vec3 vNormal;
    varying vec2 vUv;
    void main() {
      vec4 wp = uModel * vec4(aPos, 1.0);
      vWorldPos = wp.xyz;
      vNormal = normalize(vec3(uModel * vec4(aNormal, 0.0)));
      vUv = aUv;
      gl_Position = uMVP * wp;
    }
  """

  const val TEXTURED_MODEL_FRAG = """
    precision mediump float;
    varying vec3 vWorldPos;
    varying vec3 vNormal;
    varying vec2 vUv;

    uniform sampler2D uTex;
    uniform float uHasTex;
    uniform vec4 uBaseColorFactor;
    uniform float uAlphaCutoff;

    uniform vec3 uCamPos;
    uniform vec3 uSunDir;
    uniform vec3 uSunColor;
    uniform vec3 uSunGlowColor;
    uniform vec3 uAmbientSky;
    uniform vec3 uAmbientGround;
    uniform vec3 uRimColor;
    uniform vec3 uFogColor;
    uniform float uFogDensity;
    uniform vec3 uPointLightPos;
    uniform vec3 uPointLightColor;
    uniform float uPointLightIntensity;

    void main() {
      vec4 texSample = uHasTex > 0.5 ? texture2D(uTex, vUv) : vec4(1.0);
      vec4 base = texSample * uBaseColorFactor;
      if (uAlphaCutoff >= 0.0 && base.a < uAlphaCutoff) discard;

      vec3 n = normalize(vNormal);
      vec3 viewVec = uCamPos - vWorldPos;
      float dist = length(viewVec);
      vec3 v = viewVec / max(dist, 0.0001);
      vec3 l = normalize(uSunDir);

      float hemi = n.y * 0.5 + 0.5;
      vec3 ambient = mix(uAmbientGround, uAmbientSky, hemi) * 1.15;

      float ndl = dot(n, l);
      float diff = max(ndl * 0.72 + 0.28, 0.0);
      float hardSun = max(ndl, 0.0);
      vec3 sunLit = uSunColor * (diff * 0.58 + hardSun * 0.45);

      float rim = pow(max(1.0 - max(dot(n, v), 0.0), 0.0001), 3.0);
      float sunBack = pow(max(dot(-v, l), 0.0001), 2.2);
      vec3 rimLight = uRimColor * rim * (0.22 + 0.36 * sunBack);

      vec3 pVec = uPointLightPos - vWorldPos;
      float pDist = length(pVec);
      float pAtten = uPointLightIntensity / (1.0 + pDist * pDist * 0.0028);
      float pDiff = max(dot(n, pVec / max(pDist, 0.001)) * 0.7 + 0.3, 0.0);
      vec3 pointLit = uPointLightColor * pDiff * pAtten;

      vec3 col = base.rgb * (ambient + sunLit + pointLit) + rimLight;

      float heightFactor = exp(-max(vWorldPos.y - 4.0, 0.0) * 0.011);
      float fogDistTerm = max(dist * uFogDensity * (0.72 + 0.55 * heightFactor), 0.0001);
      float fogAmt = 1.0 - exp(-pow(fogDistTerm, 1.45));
      fogAmt = clamp(fogAmt, 0.0, 0.94);
      float fogSunScatter = pow(max(dot(-v, l), 0.0001), 3.0);
      vec3 finalFog = mix(uFogColor, uSunGlowColor, fogSunScatter * 0.42);
      col = mix(col, finalFog, fogAmt);

      col = col / (col + vec3(0.95)) * 1.50;
      gl_FragColor = vec4(col, 1.0);
    }
  """
}
