package sanadianhud;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import com.mojang.blaze3d.resource.ResourceHandle;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

/** The blurred world behind panels. Where it cannot work, panels are simply see-through. */
public final class Frost {
	private static final Identifier ID = Identifier.fromNamespaceAndPath("sanadianhud", "frost");
	private static final Set<Identifier> TARGETS = Set.of(PostChain.MAIN_TARGET_ID, ID);
	/** The blurred picture is this many times smaller than the screen, which is not visible and saves a lot of work. */
	private static final int SMALLER = 4;

	private static final CrossFrameResourcePool POOL = new CrossFrameResourcePool(3);

	private static RenderPipeline pipeline;
	private static RenderTarget blurred;
	/** Whether the game calls this class before it draws the screen. */
	private static boolean connected;
	private static boolean wanted;
	private static boolean failed;

	private Frost() {}

	/** Has to run before the game loads its shaders. */
	static void register() {
		try {
			pipeline = RenderPipelines.registerOptional(RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
					.withLocation(Identifier.fromNamespaceAndPath("sanadianhud", "pipeline/frost"))
					.withFragmentShader(Identifier.fromNamespaceAndPath("sanadianhud", "core/frost"))
					.withBindGroupLayout(BindGroupLayouts.SAMPLER1)
					.build());
		} catch (RuntimeException | LinkageError e) {
			fail(e);
		}
	}

	private static void fail(Throwable e) {
		failed = true;
		SanadianHud.LOGGER.warn("The blur behind panels does not work here", e);
	}

	/** Whether blurred panels can be drawn in this frame. */
	static boolean ready() {
		if (failed || !connected || Minecraft.getInstance().level == null) return false;
		if (wanted) return true;
		try {
			if (RenderSystem.getCompiledPipelineNullable(pipeline) == null) return false;
			Window window = Minecraft.getInstance().getWindow();
			int width = Math.max(1, Math.ceilDiv(window.getWidth(), SMALLER));
			int height = Math.max(1, Math.ceilDiv(window.getHeight(), SMALLER));
			if (blurred == null) blurred = new TextureTarget("Sanadian HUD blur", width, height, GpuFormat.RGBA8_UNORM, null);
			else if (blurred.width != width || blurred.height != height) blurred.resize(width, height);
			return wanted = true;
		} catch (RuntimeException | LinkageError e) {
			fail(e);
			return false;
		}
	}

	/** Draws a part of the blurred world in the shape of a white texture. */
	static void draw(GuiGraphicsExtractor graphics, AbstractTexture shape, int x, int y, int width, int height, float u0, float v0, float u1, float v1, float alpha) {
		TextureSetup textures = TextureSetup.doubleTexture(shape.getTextureView(), shape.getSampler(), blurred.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
		graphics.guiRenderState.addGuiElement(new BlitRenderState(pipeline, textures, new Matrix3x2f(graphics.pose()), x, y, x + width, y + height, u0, u1, v0, v1, Colors.fade(0xFFFFFFFF, alpha), graphics.scissorStack.peek()));
	}

	/** Blurs the finished world when a panel of this frame needs it. */
	public static void beforeScreen() {
		connected = true;
		if (!wanted) return;
		wanted = false;
		try {
			Minecraft client = Minecraft.getInstance();
			PostChain blur = client.getShaderManager().isPostEffectValid(ID, TARGETS) ? client.getShaderManager().getPostChain(ID, TARGETS) : null;
			if (blur == null) throw new IllegalStateException("The blur effect did not load");
			RenderTarget world = client.gameRenderer.mainRenderTarget();
			FrameGraphBuilder frame = new FrameGraphBuilder();
			blur.addToFrame(frame, blurred.width, blurred.height, new Targets(Map.of(PostChain.MAIN_TARGET_ID, frame.importExternal("main", world), ID, frame.importExternal("blurred", blurred))));
			frame.execute(POOL);
			POOL.endFrame();
		} catch (RuntimeException | LinkageError e) {
			fail(e);
		}
	}

	private static final class Targets implements PostChain.TargetBundle {
		private final Map<Identifier, ResourceHandle<RenderTarget>> handles;

		private Targets(Map<Identifier, ResourceHandle<RenderTarget>> handles) {
			this.handles = new HashMap<>(handles);
		}

		@Override
		public void replace(Identifier id, ResourceHandle<RenderTarget> handle) {
			handles.put(id, handle);
		}

		@Override
		public ResourceHandle<RenderTarget> get(Identifier id) {
			return handles.get(id);
		}
	}
}
