/*
 *    This file is part of the Distant Horizons mod
 *    licensed under the GNU LGPL v3 License.
 *
 *    Copyright (C) 2020 James Seibel
 *
 *    This program is free software: you can redistribute it and/or modify
 *    it under the terms of the GNU Lesser General Public License as published by
 *    the Free Software Foundation, version 3.
 *
 *    This program is distributed in the hope that it will be useful,
 *    but WITHOUT ANY WARRANTY; without even the implied warranty of
 *    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *    GNU Lesser General Public License for more details.
 *
 *    You should have received a copy of the GNU Lesser General Public License
 *    along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.seibel.distanthorizons.fabric.mixins.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

#if MC_VER == MC_1_21_4
import net.irisshaders.iris.compat.dh.DHCompat;
import net.irisshaders.iris.shadows.frustum.FrustumHolder;
import net.irisshaders.iris.uniforms.CameraUniforms;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Uses Minecraft's captured G-buffer projection for the vanilla terrain shadow
 * frustum while keeping Iris/DH's Distant Horizons projection for LOD shadows.
 * This implementation is intentionally limited to the Iris 1.8.2 / MC 1.21.4
 * combination used by the DH 3.3.3 target.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shadows.ShadowRenderer", remap = false)
public abstract class MixinGrafunIrisDualShadowFrustums
{
	@Shadow(remap = false)
	private final boolean shouldRenderDH = false;

	@Shadow(remap = false)
	private final float renderDistanceMultiplier = 0.0F;

	@Unique
	private boolean grafun$forceNativeProjection;

	@Unique
	private boolean grafun$loggedDualFrustum;

	@Unique
	private FrustumHolder grafun$nativeFrustumHolder;

	@Shadow(remap = false)
	private FrustumHolder createShadowFrustum(float renderDistanceMultiplier, FrustumHolder holder)
	{
		throw new AssertionError();
	}

	@Redirect(
			method = "createShadowFrustum",
			at = @At(
					value = "INVOKE",
					target = "Lnet/irisshaders/iris/compat/dh/DHCompat;getProjection()Lorg/joml/Matrix4f;",
					remap = false
			),
			remap = false
	)
	private Matrix4f grafun$selectProjection()
	{
		if (this.grafun$forceNativeProjection)
		{
			return new Matrix4f(CapturedRenderingState.INSTANCE.getGbufferProjection());
		}
		return DHCompat.getProjection();
	}

	@ModifyArg(
			method = "renderShadows",
			at = @At(
					value = "INVOKE",
					target = "Lnet/irisshaders/iris/mixin/LevelRendererAccessor;invokeSetupRender(Lnet/minecraft/class_4184;Lnet/minecraft/class_4604;ZZ)V",
					remap = false
			),
			index = 1,
			remap = false
	)
	private Frustum grafun$nativeTerrainFrustum(Frustum originalFrustum)
	{
		if (!this.shouldRenderDH || !DHCompat.hasRenderingEnabled())
		{
			return originalFrustum;
		}

		if (this.grafun$nativeFrustumHolder == null)
		{
			this.grafun$nativeFrustumHolder = new FrustumHolder();
		}

		this.grafun$forceNativeProjection = true;
		try
		{
			this.grafun$nativeFrustumHolder = this.createShadowFrustum(
					this.renderDistanceMultiplier,
					this.grafun$nativeFrustumHolder
			);
		}
		catch (Throwable throwable)
		{
			this.grafun$forceNativeProjection = false;
			throw throwable;
		}
		this.grafun$forceNativeProjection = false;

		Frustum nativeFrustum = this.grafun$nativeFrustumHolder.getFrustum();
		Vector3d cameraPosition = CameraUniforms.getUnshiftedCameraPosition();
		nativeFrustum.setPosition(cameraPosition.x(), cameraPosition.y(), cameraPosition.z());

		if (!this.grafun$loggedDualFrustum)
		{
			this.grafun$loggedDualFrustum = true;
			System.out.println("[DHShadowFix/Grafun] dual frustums ACTIVE: vanilla=GBuffer, DH=DHProjection, original advanced culling preserved");
		}
		return nativeFrustum;
	}
}
#else
/**
 * Iris dual-frustum injection is currently implemented for Minecraft 1.21.4 only.
 * Keep a pseudo mixin stub in other version builds so the shared mixin config can
 * remain valid without linking against version-specific Iris internals.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shadows.ShadowRenderer", remap = false)
public abstract class MixinGrafunIrisDualShadowFrustums
{
}
#endif
