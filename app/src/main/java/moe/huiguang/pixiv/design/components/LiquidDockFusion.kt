/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.design.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.itos.coui.backdrop.CouiBackdrop
import kotlin.math.ceil
import kotlin.math.roundToInt

private fun RuntimeShader.bounds(name: String, rect: Rect, origin: Offset) {
    setFloatUniform(name, rect.left - origin.x, rect.top - origin.y, rect.right - origin.x, rect.bottom - origin.y)
}

/** Record glass only. The artwork is a separate backdrop; vector icons are drawn afterwards. */
@Composable
internal fun LiquidDockFusion(
    backdrop: CouiBackdrop,
    dark: Boolean,
    field: DockField?,
    content: @Composable BoxScope.() -> Unit,
) {
    val shader = remember { runCatching { RuntimeShader(DockTransferShader) }.getOrNull() }
    val follower = field?.takeUnless { it.actionLink }?.let { liquidFollower(it.center) }
    val hosts = rememberGraphicsLayer()
    val droplet = rememberGraphicsLayer()
    val patch = rememberGraphicsLayer()
    val modifier = Modifier.fillMaxSize().drawWithContent {
        if (field == null || shader == null) return@drawWithContent drawContent()
        val half = ceil(field.radius * 2.75f).toInt()
        val side = half * 2
        val x = field.center.x.roundToInt() - half
        val y = field.center.y.roundToInt() - half
        val origin = Offset(x.toFloat(), y.toFloat())
        val trail = liquidTrail((follower?.value ?: field.center) - field.center, field.radius)
        val local = field.center - origin + trail
        hosts.record { this@drawWithContent.drawContent() }
        val effect = runCatching {
            shader.bounds("bar", field.bar, origin)
            shader.bounds("tray", field.tray, origin)
            shader.bounds("action", field.button, origin)
            shader.setFloatUniform("drop", local.x, local.y, field.radius, field.presence)
            shader.setFloatUniform("trail", trail.x, trail.y)
            shader.setFloatUniform("actionLink", if (field.actionLink) 1f else 0f)
            shader.setFloatUniform("corner", field.corner)
            shader.setFloatUniform("side", side.toFloat())
            RenderEffect.createRuntimeShaderEffect(shader, "glass").asComposeRenderEffect()
        }.getOrNull()
        if (effect == null) return@drawWithContent drawLayer(hosts)
        patch.renderEffect = effect
        patch.record(size = IntSize(side, side * 2)) {
            clipRect(bottom = side.toFloat()) {
                translate(-origin.x, -origin.y) { drawLayer(hosts) }
            }
            translate(half - droplet.size.width / 2f, side + half - droplet.size.height / 2f) {
                drawLayer(droplet)
            }
        }
        // Replace the square, never draw another translucent surface over the hosts.
        clipRect(origin.x, origin.y, origin.x + side, origin.y + side, ClipOp.Difference) { drawLayer(hosts) }
        translate(origin.x, origin.y) {
            clipRect(right = side.toFloat(), bottom = side.toFloat()) { drawLayer(patch) }
        }
    }
    Box(modifier) {
        content()
        if (field != null && shader != null) {
            val radius = field.radius
            GlowSurface(
                backdrop = backdrop,
                dark = dark,
                interactive = false,
                toolbarMaterial = true,
                disableShadow = true,
                modifier = Modifier.align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset { IntOffset((field.center.x - radius).roundToInt(), (field.center.y - radius).roundToInt()) }
                    .size(with(LocalDensity.current) { (radius * 2f).toDp() })
                    .drawWithContent { droplet.record { this@drawWithContent.drawContent() } },
            ) { }
        }
    }
}

// The upper tile is the existing pair and drawer. The lower tile is an independent COUI
// droplet. Only displace their samples: no second blur, painted border, or synthetic shadow.
private const val DockTransferShader = """
uniform shader glass;
uniform float4 bar;
uniform float4 tray;
uniform float4 action;
uniform float4 drop;
uniform float2 trail;
uniform float actionLink;
uniform float corner;
uniform float side;

float rounded(float2 p, float4 rect, float r) {
    float2 q = abs(p - (rect.xy + rect.zw) * 0.5) - (rect.zw - rect.xy) * 0.5 + r;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

float joinField(float a, float b, float k) {
    float t = max(k - abs(a - b), 0.0) / k;
    return min(a, b) - k * t * t * t / 6.0;
}

half4 main(float2 p) {
    if (p.y >= side) return half4(0.0);
    half4 original = glass.eval(p);
    float r = drop.z;
    float2 v = p - drop.xy;
    // Stretch only along the recent motion, never the foreground glyph.
    float2 axis = trail / max(length(trail), 0.01);
    v -= axis * dot(v, axis) * (0.62 * length(trail) / r);
    float len = length(v);
    if (len > 2.55 * r) return original;
    float ball = len - r * (1.0 - actionLink * (1.0 - drop.w) * 0.78);
    float db = rounded(p, bar, min(bar.z-bar.x, bar.w-bar.y)*0.5);
    float dt = rounded(p, tray, corner);
    float da = rounded(p, action, (action.z-action.x)*0.5);
    // A button press joins the side gap only. A real drag may reach any rim.
    float host = min(db, da);
    if (actionLink < 0.5) host = min(host, dt);
    float d = joinField(host, ball, r * mix(1.14, 1.55, actionLink));
    // Cut two capsule ends into the negative space. Their radius is half the
    // actual gap, so both shoulders meet the straight rims tangentially.
    float h = max(0.5 * (tray.y - bar.w), 0.1);
    float mid = tray.y - h;
    float dy = abs(drop.y - mid);
    float across = 1.0 - smoothstep(r*0.52, r*1.14, dy);
    float corridor = min(p.x - bar.x, bar.z - p.x);
    corridor = min(corridor, min(p.x - tray.x, tray.z - p.x));
    across *= smoothstep(r*0.6, r*1.2, corridor);
    float width = sqrt(max(r*r - dy*dy, 0.0)) + 1.30*h;
    float2 notch = float2(max(width - abs(v.x), 0.0), p.y - mid);
    float channel = h - length(notch);
    float band = 1.0 - smoothstep(h, h + r*0.48, abs(p.y-mid));
    d = mix(d, channel, across * band * (1.0 - actionLink));
    // Outside the displaced edge the input still contains the genuine COUI shadow.
    // In particular, a transparent texel from the droplet must not erase that shadow.
    float coverage = 1.0 - smoothstep(0.0, 0.055*r, d);
    if (coverage <= 0.0) return original;
    float inside = smoothstep(-0.68*r, -0.08*r, host);
    float influence = 1.0 - smoothstep(0.0, 0.80*r, ball - host);
    // Shift the sampled rim inward at the join. Away from the seam the original
    // COUI material is untouched. Keep its own coverage at the new outer edge.
    float reach = max(0.0, r + d);
    float2 source = float2(0.5*side) + v * (reach / max(len, 0.01));
    half4 liquid = glass.eval(source + float2(0.0, side));
    float weight = drop.w * coverage * inside * max(influence, smoothstep(0.0, 0.035*r, host-d));
    return mix(original, liquid, half(weight));
}
"""
