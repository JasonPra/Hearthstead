package org.Azkerashh.hearthstead.client.villager;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.EnumSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.AnimationUtils;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Riftfall villager geometry. Garment parts follow the inherited humanoid animations
 * through their parent limbs.
 */
public final class VillagerModel<T extends net.minecraft.world.entity.LivingEntity>
        extends HumanoidModel<T> {
    public enum Role {
        RECEPTIONIST,
        QUARTERMASTER,
        APPRAISER,
        GUARD,
        PEASANT,
        MAGE,
        BLACKSMITH,
        ALCHEMIST,
        TAILOR,
        FARMER,
        FISHERMAN,
        SHEPHERD,
        MASON,
        FLETCHER,
        LEATHERWORKER,
        CARTOGRAPHER,
        CLERIC,
        BUTCHER,
        ARCHITECT,
        RANGER,
        COURIER
    }

    public enum Cut {
        STANDARD,
        DESERT,
        TROPICAL,
        WINTER
    }

    private static final float DRESS_WIDTH = 7.7F;
    private static final float DRESS_TOP = -.2F;
    private static final float DRESS_HEIGHT = 10.15F;
    private static final float DRESS_FRONT = -2.49F;
    private static final float DRESS_DEPTH = 4.6F;
    private static final float BODICE_CONTOUR_DEPTH = 1.12F;
    private static final float BODICE_CONTOUR_CENTER = 3.15F;
    private static final float NECKLINE_END = (1F - DRESS_TOP) / DRESS_HEIGHT;
    private static final float[] BODICE_COLUMNS = {0, .11F, .25F, .5F, .75F, .89F, 1};

    private final boolean hasSkirt;
    private final boolean childSkirt;
    private final CuffCloth cuffs;
    private final Map<T, DeathPose> deathPoses = new WeakHashMap<>();
    private final Map<T, SkirtCloth> skirts = new WeakHashMap<>();
    private SkirtCloth activeSkirt;
    private boolean restingCorpse;

    public VillagerModel(Role role, boolean female) {
        this(role, female, false);
    }

    public VillagerModel(Role role, boolean female, boolean helmeted) {
        this(role, female, helmeted, Cut.STANDARD);
    }

    public VillagerModel(
            Role role, boolean female, boolean helmeted, Cut cut) {
        super(layer(role, female, helmeted, cut).bakeRoot());
        hasSkirt = female && role == Role.PEASANT;
        childSkirt = false;
        cuffs = role == Role.PEASANT && cut == Cut.STANDARD ? new CuffCloth() : null;
    }

    VillagerModel(boolean female, boolean child) {
        super((child ? childLayer(female) : layer(Role.PEASANT, female)).bakeRoot());
        hasSkirt = female;
        childSkirt = child;
        cuffs = child ? null : new CuffCloth();
    }

    @Override
    public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch) {
        head.resetPose();
        body.resetPose();
        leftArm.resetPose();
        rightArm.resetPose();
        leftLeg.resetPose();
        rightLeg.resetPose();
        leftArm.getChild("lower").resetPose();
        rightArm.getChild("lower").resetPose();
        leftLeg.getChild("lower").resetPose();
        rightLeg.getChild("lower").resetPose();
        super.setupAnim(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);

        var deathPose = deathPoses.computeIfAbsent(entity, ignored -> new DeathPose());
        if (entity.isDeadOrDying()) {
            float partialTick = Mth.clamp(ageInTicks - entity.tickCount, 0, 1);
            if (deathPose.ragdoll == null) {
                var snapshot = entity.tickCount - deathPose.snapshotTick <= 3 && deathPose.snapshot != null
                        ? deathPose.snapshot : VillagerDeathRagdoll.Snapshot.capture(this, young);
                deathPose.ragdoll = new VillagerDeathRagdoll(entity, deathPose.yaw,
                        VillagerDeathRagdoll.renderOrigin(entity, partialTick), young, snapshot,
                        snapshot == deathPose.snapshot ? deathPose.previousSnapshot : null);
                deathPose.snapshot = null;
                deathPose.previousSnapshot = null;
            }
            deathPose.ragdoll.apply(this, entity, partialTick);
        } else {
            updateLivingPose(entity, limbSwingAmount, ageInTicks);
            if (deathPose.snapshotTick != entity.tickCount || deathPose.ragdoll != null) {
                deathPose.previousSnapshot = deathPose.snapshotTick == entity.tickCount - 1
                        ? deathPose.snapshot : null;
                deathPose.snapshotTick = entity.tickCount;
                deathPose.snapshot = VillagerDeathRagdoll.Snapshot.capture(this, young);
                deathPose.ragdoll = null;
            }
        }
        restingCorpse = entity.deathTime > 10;
        if (deathPose.ragdoll != null && deathPose.ragdoll.clothCanRest(entity.deathTime)) {
            activeSkirt = skirts.get(entity);
        } else {
            updateSkirt(entity, ageInTicks);
        }
    }

    Vec3 ragdollShadowCenter(T entity) {
        var pose = deathPoses.get(entity);
        return pose == null || pose.ragdoll == null ? null : pose.ragdoll.shadowCenter();
    }

    float deathYaw(T entity, float yaw) {
        var pose = deathPoses.computeIfAbsent(entity, ignored -> new DeathPose());
        if (pose.ragdoll == null) {
            pose.yaw = yaw;
        }
        return pose.yaw;
    }

    private static final class DeathPose {
        private int snapshotTick = -1;
        private float yaw;
        private VillagerDeathRagdoll.Snapshot snapshot;
        private VillagerDeathRagdoll.Snapshot previousSnapshot;
        private VillagerDeathRagdoll ragdoll;
    }

    private void updateLivingPose(T entity, float limbSwingAmount, float ageInTicks) {
        var epicPose = VillagerEpicFightPose.sample(entity, ageInTicks, limbSwingAmount);
        float idle = Mth.clamp(1F - limbSwingAmount * 6F, 0F, 1F);
        if (riding || swimAmount > 0 || entity.getFallFlyingTicks() > 4 || attackTime > 0 || entity.isUsingItem()) {
            idle = 0F;
        }
        // Remove only the inherited idle bob. The normal locomotion and action poses remain intact.
        if (rightArmPose == ArmPose.EMPTY) {
            AnimationUtils.bobModelPart(rightArm, ageInTicks, -idle);
        }
        if (leftArmPose == ArmPose.EMPTY) {
            AnimationUtils.bobModelPart(leftArm, ageInTicks, idle);
        }
        if (epicPose != null) {
            idle *= 1F - epicPose.blend();
        }
        // A deterministic phase offset keeps villagers from inhaling in unison.
        float phase = (entity.getId() & 31) * .41F;
        float inhale = (.5F - .5F * Mth.cos(ageInTicks * .083F + phase)) * idle;
        body.xScale = 1F + .016F * inhale;
        body.zScale = 1F + .056F * inhale;
        body.yScale = 1F + .025F * inhale;
        // Stretch upward from the belt line and roll the relaxed arms out with the inhale.
        body.y -= 10F * (body.yScale - 1F);
        boolean fittedShoulders = hasSkirt && !childSkirt;
        if (fittedShoulders) {
            // Bring the shoulders closer than the vanilla ±5 pivots, but leave room for the sleeves.
            float shoulderX = .25F * Mth.cos(body.yRot);
            float shoulderZ = .25F * Mth.sin(body.yRot);
            leftArm.x -= shoulderX;
            rightArm.x += shoulderX;
            leftArm.z += shoulderZ;
            rightArm.z -= shoulderZ;
        }
        // Keep the resting angle small; the inhale adds a little more wrist clearance.
        float armRoll = (fittedShoulders ? .045F * idle : 0F) + .035F * inhale;
        if (leftArmPose == ArmPose.EMPTY) {
            leftArm.y -= .20F * inhale;
            leftArm.zRot -= armRoll;
        }
        if (rightArmPose == ArmPose.EMPTY) {
            rightArm.y -= .20F * inhale;
            rightArm.zRot += armRoll;
        }
        if (epicPose != null) {
            epicPose.apply(this);
        }
        if (cuffs != null && !riding && swimAmount <= 0 && attackTime <= 0 && !entity.isUsingItem()) {
            BeltClearance.apply(body, leftArm, rightArm, fittedShoulders,
                    leftArmPose == ArmPose.EMPTY, rightArmPose == ArmPose.EMPTY);
        }
    }

    private void updateSkirt(T entity, float ageInTicks) {
        if (!hasSkirt) {
            return;
        }
        activeSkirt = skirts.computeIfAbsent(entity, ignored -> childSkirt
                ? new SkirtCloth(9.45F, 21.5F, 4.1F, 2.6F)
                : new SkirtCloth(9.95F, 21F, 4.5F, 2.85F));
        var bodyPose = new PoseStack();
        body.translateAndRotate(bodyPose);
        var intoSkirtSpace = new Matrix4f(bodyPose.last().pose()).invert();
        float legBottom = childSkirt ? 11.2F : 12.35F;
        float legWidth = childSkirt ? 2.05F : 2.5F;
        float cuffBottom = childSkirt ? 8.35F : 6.45F;
        float handBottom = childSkirt ? 9.15F : 10.15F;
        var gravity = new Vector3f(0, .085F, 0);
        if (entity.isDeadOrDying()) {
            // A sideways corpse still has world-down gravity in its garment frame.
            intoSkirtSpace.transformDirection(gravity);
        }
        activeSkirt.update(ageInTicks, gravity, new SkirtCloth.Collider[] {
                new SkirtCloth.Collider(new Matrix4f(),
                        new Vector3f(-3.68F, childSkirt ? 2 : DRESS_TOP, -2.18F),
                        new Vector3f(3.68F, childSkirt ? 13.03F : 12.03F, 2.18F), true),
                upperCollider(leftLeg, intoSkirtSpace, -legWidth, -.35F, -2.35F,
                        legWidth, leftLeg.getChild("lower").y + .3F, 2.35F, true),
                upperCollider(rightLeg, intoSkirtSpace, -legWidth, -.35F, -2.35F,
                        legWidth, rightLeg.getChild("lower").y + .3F, 2.35F, true),
                lowerCollider(leftLeg, intoSkirtSpace, -legWidth, -.3F, -2.95F,
                        legWidth, legBottom, 2.55F, true),
                lowerCollider(rightLeg, intoSkirtSpace, -legWidth, -.3F, -2.95F,
                        legWidth, legBottom, 2.55F, true),
                upperCollider(leftArm, intoSkirtSpace, -1.55F, -2.4F, -2.65F,
                        2.55F, leftArm.getChild("lower").y + .25F, 2.65F, false),
                upperCollider(rightArm, intoSkirtSpace, -2.55F, -2.4F, -2.65F,
                        1.55F, rightArm.getChild("lower").y + .25F, 2.65F, false),
                lowerCollider(leftArm, intoSkirtSpace, -1.55F, -.25F, -2.65F,
                        2.55F, cuffBottom, 2.65F, false),
                lowerCollider(rightArm, intoSkirtSpace, -2.55F, -.25F, -2.65F,
                        1.55F, cuffBottom, 2.65F, false),
                lowerCollider(leftArm, intoSkirtSpace, -1.15F, cuffBottom - .2F - leftArm.getChild("lower").y, -2.15F,
                        2.15F, handBottom, 2.15F, false),
                lowerCollider(rightArm, intoSkirtSpace, -2.15F, cuffBottom - .2F - rightArm.getChild("lower").y, -2.15F,
                        1.15F, handBottom, 2.15F, false)
        });
    }

    private static SkirtCloth.Collider upperCollider(ModelPart part, Matrix4f intoSkirtSpace,
            float minX, float minY, float minZ, float maxX, float maxY, float maxZ, boolean insideSkirt) {
        var pose = new PoseStack();
        part.translateAndRotate(pose);
        return skirtCollider(pose, intoSkirtSpace, minX, minY, minZ, maxX, maxY, maxZ, insideSkirt);
    }

    private static SkirtCloth.Collider lowerCollider(ModelPart part, Matrix4f intoSkirtSpace,
            float minX, float minY, float minZ, float maxX, float maxY, float maxZ, boolean insideSkirt) {
        var pose = new PoseStack();
        part.translateAndRotate(pose);
        var lower = part.getChild("lower");
        lower.translateAndRotate(pose);
        return skirtCollider(pose, intoSkirtSpace, minX, minY, minZ, maxX, maxY - lower.y, maxZ, insideSkirt);
    }

    private static SkirtCloth.Collider skirtCollider(PoseStack pose, Matrix4f intoSkirtSpace,
            float minX, float minY, float minZ, float maxX, float maxY, float maxZ, boolean insideSkirt) {
        var partToSkirt = intoSkirtSpace.mul(pose.last().pose(), new Matrix4f());
        // Keep dimensions and collision transforms in model pixels throughout the solver.
        partToSkirt.setTranslation(partToSkirt.m30() * 16, partToSkirt.m31() * 16, partToSkirt.m32() * 16);
        return new SkirtCloth.Collider(partToSkirt.invert(),
                new Vector3f(minX, minY, minZ), new Vector3f(maxX, maxY, maxZ), insideSkirt);
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer sink, int light, int overlay, int color) {
        if (restingCorpse) {
            overlay = OverlayTexture.NO_OVERLAY;
        }
        super.renderToBuffer(pose, sink, light, overlay, color);
        if ((!hasSkirt && cuffs == null) || !body.visible || body.skipDraw) {
            return;
        }
        pose.pushPose();
        if (young) {
            // Match the child body transform used by HumanoidModel's AgeableListModel.
            pose.scale(.5F, .5F, .5F);
            pose.translate(0, 24F / 16, 0);
        }
        body.translateAndRotate(pose);
        if (cuffs != null) {
            var bodyPose = new PoseStack();
            body.translateAndRotate(bodyPose);
            var intoBody = new Matrix4f(bodyPose.last().pose()).invert();
            renderCuff(pose.last(), sink, intoBody, leftArm, true, light, overlay, color);
            renderCuff(pose.last(), sink, intoBody, rightArm, false, light, overlay, color);
        }
        if (hasSkirt && !childSkirt) {
            renderBodice(pose.last(), sink, light, overlay, color);
        }
        if (activeSkirt != null) {
            activeSkirt.render(pose.last(), sink, light, overlay, color);
        }
        pose.popPose();
    }

    private void renderCuff(PoseStack.Pose pose, VertexConsumer sink, Matrix4f intoBody,
            ModelPart arm, boolean left, int light, int overlay, int color) {
        if (arm.visible && !arm.skipDraw) {
            var armPose = new PoseStack();
            arm.translateAndRotate(armPose);
            var forearm = arm.getChild("lower");
            forearm.translateAndRotate(armPose);
            armPose.translate(0, -forearm.y / 16F, 0);
            var armToBody = intoBody.mul(armPose.last().pose(), new Matrix4f());
            cuffs.render(pose, sink, armToBody, left, hasSkirt, activeSkirt, light, overlay, color);
        }
    }

    private static void renderBodice(PoseStack.Pose pose, VertexConsumer sink, int light, int overlay, int color) {
        // Replace the tunic's flat front with a faceted cloth panel that joins the original sides.
        for (int row = 0; row < 9; row++) {
            float v0 = bodiceRow(row);
            float v1 = bodiceRow(row + 1);
            for (int col = 0; col < BODICE_COLUMNS.length - 1; col++) {
                float u0 = BODICE_COLUMNS[col];
                float u1 = BODICE_COLUMNS[col + 1];
                // The strip is a linen section of the same surface, with identical shared positions.
                boolean linen = row == 0 && col > 0 && col < BODICE_COLUMNS.length - 2;
                bodiceVertex(pose, sink, u1, v0, linen, light, overlay, color);
                bodiceVertex(pose, sink, u0, v0, linen, light, overlay, color);
                bodiceVertex(pose, sink, u0, v1, linen, light, overlay, color);
                bodiceVertex(pose, sink, u1, v1, linen, light, overlay, color);
            }
        }
    }

    private static float bodiceRow(int row) {
        // Place a seam-free mesh row at the contour's peak, independent of the tunic length.
        float peak = (BODICE_CONTOUR_CENTER - DRESS_TOP) / DRESS_HEIGHT;
        if (row == 0) {
            return 0;
        }
        return row <= 4 ? Mth.lerp((row - 1) / 3F, NECKLINE_END, peak)
                : Mth.lerp((row - 4) / 5F, peak, 1F);
    }

    private static void bodiceVertex(PoseStack.Pose pose, VertexConsumer sink, float u, float v,
            boolean linen, int light, int overlay, int color) {
        float height = DRESS_TOP + v * DRESS_HEIGHT;
        float contour = Math.clamp(1 - Math.abs(height - BODICE_CONTOUR_CENTER) / 3.15F, 0, 1);
        float across = 4 * u * (1 - u);
        float depth = DRESS_FRONT - BODICE_CONTOUR_DEPTH * across * contour;
        float dx = -BODICE_CONTOUR_DEPTH * (4 - 8 * u) * contour / DRESS_WIDTH;
        float dy = contour > 0 ? BODICE_CONTOUR_DEPTH * across * Math.signum(height - BODICE_CONTOUR_CENTER) / 3.15F : 0;
        float normal = (float) Math.sqrt(dx * dx + dy * dy + 1);
        float textureU = linen ? 64 + u * 8 : 64 + DRESS_DEPTH + u * DRESS_WIDTH;
        float textureV = linen ? 101 + v / NECKLINE_END : DRESS_DEPTH + v * DRESS_HEIGHT;
        sink.addVertex(pose, (u - .5F) * DRESS_WIDTH / 16, height / 16, depth / 16)
                .setColor(color).setUv(textureU / 128, textureV / 128)
                .setOverlay(overlay).setLight(light).setNormal(pose, dx / normal, dy / normal, -1 / normal);
    }

    private static LayerDefinition childLayer(boolean female) {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();

        // HumanoidModel already scales the head and body separately for babies.
        // Its baby head translation is applied after the head scale. Offset the
        // geometry to join the head to the shortened body at the collar.
        float headOffset = 16.0F / 3.0F;
        var head = root.addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(0, 0).addBox(-4, headOffset - 12, -4, 8, 8, 8), PartPose.ZERO);
        root.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
        cube(head, "hair", 64, 64, -4.1f, headOffset - 12.2f, -4.1f, 8.2f, 1.5f, 8.2f);
        cube(head, "back_hair", 64, 64, -4.08f, headOffset - 11, 3, 8.16f, 4.5f, 1.15f);
        if (female) {
            cube(head, "left_braid", 64, 64, -4.4f, headOffset - 8.5f, 2.4f, 1.5f, 5, 1.35f);
            cube(head, "right_braid", 64, 64, 2.9f, headOffset - 8.5f, 2.4f, 1.5f, 5, 1.35f);
        }

        var body = root.addOrReplaceChild("body",
                CubeListBuilder.create().texOffs(64, 112).addBox(-3.5f, 2, -2, 7, 11, 4), PartPose.ZERO);
        // A wool tunic or kirtle hangs below a narrow woven belt, over linen and hose.
        if (!female) {
            float hemY = 16.5f;
            cube(body, "tunic_skirt", 64, 0, -4.05f, 9.6f, -2.38f, 8.1f, hemY - 9.6f, 4.76f);
            cube(body, "stitched_hem", 96, 42, -4.1f, hemY - .85f, -2.44f, 8.2f, .91f, 4.88f);
        }
        cube(body, "woven_belt", 64, 42, -3.83f, 8.8f, -2.34f, 7.66f, 1.05f, 4.68f);
        cube(body, "belt_end", 96, 42, 1.35f, 9.15f, -2.6f, .75f, 3.1f, .35f);

        var right = limb(root, "right_arm", PartPose.offset(-4.5f, 3, 0),
                40, 16, false, -2, -1, -1.5f, 3, 10, 3, 4);
        var left = limb(root, "left_arm", PartPose.offset(4.5f, 3, 0),
                40, 16, true, -1, -1, -1.5f, 3, 10, 3, 4);
        right.clothing("long_sleeve", 96, 112, -2.2f, -1.15f, -1.72f, 3.4f, 8.5f, 3.44f);
        left.clothing("long_sleeve", 96, 112, -1.2f, -1.15f, -1.72f, 3.4f, 8.5f, 3.44f);
        right.clothing("linen_cuff", 112, 112, -2.23f, 7.2f, -1.76f, 3.46f, 1.05f, 3.52f);
        left.clothing("linen_cuff", 112, 112, -1.23f, 7.2f, -1.76f, 3.46f, 1.05f, 3.52f);

        var rightLeg = limb(root, "right_leg", PartPose.offset(-1.8f, 13, 0),
                96, 0, false, -1.7f, 0, -1.7f, 3.4f, 11, 3.4f, 5);
        var leftLeg = limb(root, "left_leg", PartPose.offset(1.8f, 13, 0),
                96, 0, true, -1.7f, 0, -1.7f, 3.4f, 11, 3.4f, 5);
        for (var leg : new LimbDefinition[] {rightLeg, leftLeg}) {
            leg.clothing("leather_turnshoe", 96, 32, -1.8f, 9, -2.1f, 3.6f, 2, 3.9f);
        }
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LimbDefinition limb(PartDefinition parent, String name, PartPose pose,
            int u, int v, boolean mirror, float x, float y, float z, float w, float h, float d, int pivot) {
        var upper = parent.addOrReplaceChild(name, CubeListBuilder.create()
                .texOffs(u, v).mirror(mirror).addBox(x, y, z, w, pivot - y, d), pose);
        var lower = upper.addOrReplaceChild("lower", CubeListBuilder.create()
                .texOffs(u, v + (int) (pivot - y)).mirror(mirror).addBox(x, 0, z, w, y + h - pivot, d),
                PartPose.offset(0, pivot, 0));
        return new LimbDefinition(upper, lower, pivot);
    }

    private record LimbDefinition(PartDefinition upper, PartDefinition lower, int pivot) {
        void clothing(String name, int u, int v, float x, float y, float z, float w, float h, float d) {
            float upperHeight = Math.min(h, pivot - y);
            if (upperHeight > 0) {
                cube(upper, name, u, v, x, y, z, w, upperHeight, d);
            }
            float lowerStart = Math.max(y, pivot);
            float lowerHeight = y + h - lowerStart;
            if (lowerHeight > 0) {
                cube(lower, name, u, v + Math.round(lowerStart - y), x, lowerStart - pivot, z, w, lowerHeight, d);
            }
        }
    }

    private static PartDefinition cube(
            PartDefinition parent,
            String name,
            int u,
            int v,
            float x,
            float y,
            float z,
            float w,
            float h,
            float d) {
        return parent.addOrReplaceChild(
                name,
                CubeListBuilder.create().texOffs(u, v).addBox(x, y, z, w, h, d),
                PartPose.ZERO);
    }

    public static LayerDefinition layer(Role role, boolean female) {
        return layer(role, female, false);
    }

    public static LayerDefinition layer(Role role, boolean female, boolean helmeted) {
        return layer(role, female, helmeted, Cut.STANDARD);
    }

    public static LayerDefinition layer(
            Role role, boolean female, boolean helmeted, Cut cut) {
        boolean tropical = cut == Cut.TROPICAL,
                desert = cut == Cut.DESERT,
                winter = cut == Cut.WINTER;
        boolean coveredHead = helmeted || desert || winter;
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        var head =
                root.addOrReplaceChild(
                        "head",
                        CubeListBuilder.create().texOffs(0, 0).addBox(-4, -8, -4, 8, 8, 8),
                        PartPose.ZERO);
        root.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
        float torso = female ? 7 : 8, arm = female ? 3 : 4, shoulder = female ? 4.5f : 5;
        var body =
                root.addOrReplaceChild(
                        "body",
                        CubeListBuilder.create()
                                .texOffs(16, 16)
                                .addBox(-torso / 2, 0, -2, torso, 12, 4),
                        PartPose.ZERO);
        var right = limb(root, "right_arm", PartPose.offset(-shoulder, 2, 0),
                40, 16, false, 1 - arm, -2, -2, arm, 12, 4, 4);
        var left = limb(root, "left_arm", PartPose.offset(shoulder, 2, 0),
                40, 16, true, -1, -2, -2, arm, 12, 4, 4);
        var rl = limb(root, "right_leg", PartPose.offset(-1.9f, 12, 0),
                0, 16, false, -2, 0, -2, 4, 12, 4, 6);
        var ll = limb(root, "left_leg", PartPose.offset(1.9f, 12, 0),
                0, 16, true, -2, 0, -2, 4, 12, 4, 6);
        if (!coveredHead && role != Role.CLERIC) {
            cube(head, "hair_crown", 64, 64, -4.2f, -8.35f, -4.15f, 8.4f, 1.8f, 8.3f);
            cube(head, "hair_back", 64, 64, -4.15f, -6.6f, 2.9f, 8.3f, 5.3f, 1.4f);
            if (female) {
                cube(head, "tied_hair", 64, 64, -2, -5.5f, 3.9f, 4, 3.5f, 2);
                // Offset the lower and rear faces from the head so the lock can overlap it.
                cube(head, "side_lock", 64, 64, 3.3f, -5, 2.6f, 1, 4.85f, 1.9f);
                cube(head, "braid_tail", 64, 64, -1.14f, -3, 4.61f, 2.28f, 4.15f, 1.42f);
            }
        }
        boolean mage = role == Role.MAGE || role == Role.CLERIC,
                apron =
                        java.util.Set.of(
                                        Role.BLACKSMITH,
                                        Role.ALCHEMIST,
                                        Role.TAILOR,
                                        Role.BUTCHER,
                                        Role.LEATHERWORKER,
                                        Role.MASON,
                                        Role.FLETCHER,
                                        Role.ARCHITECT)
                                .contains(role);
        boolean wearsDress = female && role == Role.PEASANT;
        float width = torso + .7f;
        if (wearsDress) {
            var faces = EnumSet.complementOf(EnumSet.of(Direction.NORTH));
            body.addOrReplaceChild("outer_tunic", CubeListBuilder.create().texOffs(64, 0)
                    .addBox(-DRESS_WIDTH / 2, DRESS_TOP, DRESS_FRONT, DRESS_WIDTH, DRESS_HEIGHT, DRESS_DEPTH, faces),
                    PartPose.ZERO);
        } else {
            cube(body, "outer_tunic", 64, 0, -width / 2, -.2f, -2.3f, width, 11.5f, 4.6f);
        }
        if (!wearsDress) {
            cube(body, "collar", 64, 96, -3, -.4f, -2.7f, 6, 1.4f, 5.4f);
        }
        cube(body, "belt", 64, 32, -width / 2 - .2f, 9, -2.65f, width + .4f, 1.3f, 5.3f);
        cube(body, "buckle", 96, 32, -.8f, 9.05f, -2.95f, 1.6f, 1.1f, .4f);
        for (var limb : new LimbDefinition[] {right, left}) {
            boolean r = limb == right;
            float x = r ? 1 - arm : -1;
            limb.clothing("layered_sleeve",
                    64,
                    0,
                    x - .2f,
                    -2.25f,
                    -2.25f,
                    arm + .4f,
                    tropical ? 4 : mage ? 10 : 8,
                    4.5f);
            if (role != Role.PEASANT || cut != Cut.STANDARD) {
                limb.clothing("turned_cuff",
                        96,
                        0,
                        x - .45f,
                        tropical ? 0.5f : mage ? 6.5f : 4.5f,
                        -2.5f,
                        arm + .9f,
                        1.8f,
                        5);
            }
        }
        for (var leg : new LimbDefinition[] {rl, ll}) {
            leg.clothing("leather_boot",
                    64,
                    32,
                    -2.15f,
                    tropical ? 10.6f : 8.4f,
                    -2.6f,
                    4.3f,
                    tropical ? 1.5f : 3.7f,
                    4.8f);
            if (tropical) {
                leg.clothing("bare_shin", 32, 32, -2.03f, 4.3f, -2.03f, 4.06f, 6.3f, 4.06f);
            }
            if (!tropical) {
                leg.clothing("boot_cuff", 64, 32, -2.35f, 8, -2.45f, 4.7f, 1.1f, 4.9f);
            }
            if (!wearsDress && role != Role.GUARD && role != Role.RANGER) {
                leg.clothing("coat_panel",
                        mage ? 64 : 96,
                        0,
                        -2.12f,
                        -.5f,
                        -2.6f,
                        4.24f,
                        desert
                                ? 9.2f
                                : tropical
                                        ? 3.4f
                                        : mage ? 9.2f : role == Role.PEASANT ? 2.4f : 5.5f,
                        5.2f);
                if (mage) {
                    leg.clothing("robe_hem", 96, 0, -2.5f, 7.5f, -2.85f, 5, 2.6f, 5.7f);
                }
            }
            if (apron) {
                leg.clothing("apron_skirt",
                        role == Role.TAILOR ? 64 : 64,
                        (role == Role.TAILOR || role == Role.BUTCHER) ? 96 : 32,
                        -2.1f,
                        -.3f,
                        -3.15f,
                        4.2f,
                        6.6f,
                        .65f);
            }
        }
        if (apron) {
            cube(
                    body,
                    "craft_apron",
                    64,
                    (role == Role.TAILOR || role == Role.BUTCHER) ? 96 : 32,
                    -3,
                    1.7f,
                    -3.1f,
                    6,
                    10.3f,
                    .75f);
            for (int side : new int[] {-1, 1}) {
                cube(
                        body,
                        "apron_strap_" + side,
                        64,
                        32,
                        side * 2.25f - .45f,
                        -.4f,
                        -3.2f,
                        .9f,
                        6,
                        .6f);
            }
            cube(body, "tool_pocket", 64, 32, 1, 6, -4, 2.2f, 2.7f, 1.2f);
            if (role == Role.ALCHEMIST) {
                for (int side : new int[] {-1, 1}) {
                    cube(body, "vial_" + side, 96, 96, side * 2 - 0.5f, 8, -4, .9f, 2, 1);
                }
            }
            if (role == Role.TAILOR) {
                cube(body, "measuring_tape", 104, 64, -2, .3f, -3.45f, 1, 8, .35f);
            }
        }
        if (role == Role.QUARTERMASTER
                || role == Role.GUARD
                || role == Role.RANGER
                || role == Role.COURIER) {
            for (int side : new int[] {-1, 1}) {
                cube(
                        body,
                        "belt_pouch_" + side,
                        64,
                        32,
                        side * 3.7f - 1.1f,
                        8,
                        -3.9f,
                        2.2f,
                        3,
                        1.8f);
            }
            body.addOrReplaceChild(
                    "shoulder_strap",
                    CubeListBuilder.create()
                            .texOffs(64, 32)
                            .addBox(-.55f, 0, -3.15f, 1.1f, 11, .45f),
                    PartPose.rotation(0, 0, .35f));
        }
        if (role == Role.COURIER) {
            cube(body, "messenger_satchel", 64, 32, -4.7f, 6, 1.6f, 4, 4.5f, 2.5f);
            cube(body, "satchel_flap", 96, 32, -4.85f, 5.8f, 3.5f, 4.3f, 1.8f, .7f);
        }
        if (role == Role.RECEPTIONIST
                || role == Role.APPRAISER
                || role == Role.CARTOGRAPHER
                || mage) {
            cube(body, "shoulder_mantle", 96, 0, -4.9f, -.35f, -3, 9.8f, 2.5f, 6);
            cube(body, "back_drape", 96, 0, -4.6f, 1, 2.45f, 9.2f, mage ? 14 : 7, .7f);
        }
        if (role == Role.RECEPTIONIST && !coveredHead) {
            cube(head, "soft_cap", 64, 0, -4.5f, -9, -4.4f, 9, 2.2f, 8.8f);
            cube(head, "cap_fold", 64, 0, -4, -10, -3.8f, 7, 1.6f, 7.6f);
        }
        if (role == Role.APPRAISER) {
            for (int side : new int[] {-1, 1}) {
                float x = side < 0 ? -3.2f : 1;
                cube(head, "spectacle_top_" + side, 96, 32, x, -5, -4.6f, 2.2f, .35f, .45f);
                cube(head, "spectacle_bottom_" + side, 96, 32, x, -3.2f, -4.6f, 2.2f, .35f, .45f);
                cube(
                        head,
                        "spectacle_edge_" + side,
                        96,
                        32,
                        side < 0 ? x : x + 1.9f,
                        -4.8f,
                        -4.6f,
                        .35f,
                        1.8f,
                        .45f);
            }
            cube(head, "spectacle_bridge", 96, 32, -1, -4.5f, -4.7f, 2, .35f, .4f);
        }
        if (mage) {
            cube(body, "embroidered_tabard", 96, 0, -1.2f, 9.8f, -3.35f, 2.4f, 12.2f, .5f);
            if (!coveredHead && role == Role.MAGE) {
                var hat =
                        head.addOrReplaceChild(
                                "wizard_hat",
                                CubeListBuilder.create(),
                                PartPose.rotation(0, 0, .08f));
                cube(hat, "brim", 64, 0, -5.6f, -9, -5.6f, 11.2f, 1, 11.2f);
                cube(hat, "crown", 64, 0, -4.4f, -12, -4.4f, 8.8f, 3.5f, 8.8f);
                cube(hat, "tip1", 64, 0, -3.2f, -15, -3.2f, 6.4f, 3.5f, 6.4f);
                cube(hat, "tip2", 64, 0, -2, -18, -2, 4, 3.5f, 4);
                cube(hat, "tip3", 64, 0, -1, -20, -1, 2, 2.5f, 2);
            }
        }
        if (role == Role.PEASANT) {
            if (!female) {
                cube(body, "patched_vest", 96, 0, -width / 2 - .1f, .5f, -2.65f, width + .2f, 7, 5.3f);
            }
            if (!coveredHead && female) {
                // Fold the kerchief back from the fringe and tie it beside the braid.
                cube(head, "kerchief_fold", 64, 96, -4.34f, -8.68f, -3.52f, 8.68f, 1.55f, 6.95f);
                cube(head, "kerchief_sides", 64, 96, -4.41f, -7.37f, -1.9f, 8.82f, 1.24f, 5.63f);
                cube(head, "kerchief_back", 64, 96, -3.82f, -8.42f, 2.91f, 7.64f, 2.76f, 1.64f);
                cube(head, "kerchief_knot", 64, 96, -3.36f, -6.18f, 4.34f, 1.46f, 1.23f, .85f);
                cube(head, "kerchief_long_tie", 64, 96, -3.51f, -5.21f, 4.43f, .87f, 2.48f, .53f);
                cube(head, "kerchief_short_tie", 64, 96, -2.61f, -5.28f, 4.55f, .63f, 1.7f, .47f);
            } else if (!coveredHead) {
                // The crown covers the hairline. Short side panels leave the ears and lower hair visible.
                // Keep the UVs inside the 32-pixel linen swatch while widening the geometry over the hair.
                head.addOrReplaceChild("coif_crown", CubeListBuilder.create().texOffs(64, 96)
                        .addBox("linen", -4, -8.82f, -3.95f, 8, 1.7f, 8,
                                new CubeDeformation(.36f, 0, .37f)), PartPose.ZERO);
                cube(head, "coif_back", 64, 96, -4.28f, -7.34f, 3.05f, 8.56f, 2.56f, 1.63f);
                cube(head, "coif_left", 64, 96, -4.49f, -7.28f, -2.9f, .86f, 2.16f, 6.68f);
                cube(head, "coif_right", 64, 96, 3.63f, -7.28f, -2.9f, .86f, 2.16f, 6.68f);
                // A turned front edge gives the cloth cap a visible hem above the eyebrows.
                cube(head, "coif_band", 64, 96, -4.18f, -7.54f, -4.49f, 8.36f, .72f, .61f);
            }
        }
        if (role == Role.FARMER && !coveredHead) {
            cube(head, "straw_brim", 64, 96, -5.5f, -8.6f, -5.5f, 11, 1, 11);
            cube(head, "straw_crown", 64, 96, -4, -11, -4, 8, 2.5f, 8);
        }
        if (role == Role.FISHERMAN) {
            for (var leg : new LimbDefinition[] {rl, ll}) {
                leg.clothing("waders", 64, 32, -2.2f, 3, -2.4f, 4.4f, 8.5f, 4.8f);
            }
            if (!coveredHead) {
                cube(head, "fishing_cap", 64, 0, -4.4f, -8.7f, -4.4f, 8.8f, 1.8f, 8.8f);
            }
        }
        if (role == Role.SHEPHERD) {
            cube(body, "wool_collar", 64, 96, -4.6f, -.4f, -3.1f, 9.2f, 3, 6.2f);
            cube(body, "wool_waistcoat", 64, 96, -width / 2 - .2f, 2, -2.7f, width + .4f, 7, 5.4f);
        }
        if (role == Role.FLETCHER) {
            cube(body, "quiver", 64, 32, 2.2f, 2, 2.6f, 2.8f, 8, 2.2f);
            for (int i = 0; i < 3; i++) {
                cube(body, "arrow_shaft_" + i, 64, 32, 2.6f + i * .7f, -1, 3, .35f, 8, .35f);
                cube(body, "arrow_feather_" + i, 104, 64, 2.2f + i * .7f, -1, 2.8f, 1.1f, 2, .7f);
            }
        }
        if (role == Role.LEATHERWORKER) {
            for (int side : new int[] {-1, 1}) {
                cube(body, "leather_tools_" + side, 64, 32, side * 3.5f - 1, 8, -4, 2, 3, 1.8f);
            }
        }
        if (role == Role.CARTOGRAPHER) {
            cube(body, "scroll_case", 64, 32, -4.2f, 4, 2.6f, 2.5f, 8, 2);
            cube(body, "map_roll", 104, 64, -3.8f, 2.8f, 2.9f, 1.7f, 2, 1.4f);
        }
        if (role == Role.CLERIC) {
            cube(body, "pendant", 96, 32, -.65f, 2, -3.4f, 1.3f, 2, .4f);
            if (!coveredHead) {
                cube(head, "hood_top", 64, 0, -4.4f, -8.7f, -4.4f, 8.8f, 1.2f, 8.8f);
                cube(head, "hood_back", 96, 0, -4.3f, -7.7f, 3, 8.6f, 8, 1.6f);
            }
        }
        if (role == Role.ARCHITECT) {
            cube(body, "drawing_case", 96, 0, 3.3f, 2.5f, 2.5f, 2.2f, 7, 2.2f);
            cube(body, "rolled_plan", 100, 64, -4.5f, 5, -3.7f, 2, 5, 1.5f);
            cube(body, "tool_belt", 64, 32, -4.5f, 8.3f, -3.1f, 9, 1.4f, 6.2f);
        }
        if (desert) {
            cube(body, "desert_shawl", 64, 96, -4.8f, -.7f, -3.1f, 9.6f, 2.8f, 6.2f);
            cube(body, "sun_drape", 64, 96, -4.4f, 1.5f, 2.8f, 8.8f, 10, .7f);
            if (!helmeted) {
                cube(head, "headwrap_crown", 64, 96, -4.3f, -8.9f, -4.3f, 8.6f, 1.6f, 8.6f);
                cube(head, "headwrap_band", 64, 0, -4.5f, -7.9f, -4.5f, 9, 1.3f, 9);
                cube(head, "headwrap_back", 64, 96, -4.3f, -6.6f, 3.2f, 8.6f, 7.5f, 1.2f);
                cube(head, "headwrap_tail", 64, 96, -4.5f, -6, -2, 1, 9, 5.5f);
            }
        }
        if (winter) {
            cube(
                    body,
                    "padded_coat",
                    64,
                    0,
                    -width / 2 - .4f,
                    -.3f,
                    -2.8f,
                    width + .8f,
                    12.2f,
                    5.8f);
            cube(body, "wool_collar", 64, 96, -5, -1.3f, -3.3f, 10, 2.3f, 6.6f);
            cube(body, "winter_cape", 96, 0, -4.7f, .5f, 3.15f, 9.4f, 13, .9f);
            for (var limb : new LimbDefinition[] {right, left}) {
                float x = limb == right ? 1 - arm : -1;
                limb.clothing("winter_sleeve", 64, 0, x - .4f, -2.3f, -2.4f, arm + .8f, 10.6f, 4.8f);
                limb.clothing("wool_cuff", 64, 96, x - .6f, 6.5f, -2.6f, arm + 1.2f, 1.6f, 5.2f);
            }
            if (!helmeted) {
                cube(head, "winter_hood_crown", 64, 0, -4.5f, -9, -4.4f, 9, 1.7f, 8.8f);
                cube(head, "winter_hood_back", 64, 0, -4.5f, -7.3f, 3.2f, 9, 8.3f, 1.4f);
                cube(head, "hood_fur_left", 64, 96, -4.6f, -7.5f, -3.7f, .9f, 7.2f, 7.5f);
                cube(head, "hood_fur_right", 64, 96, 3.7f, -7.5f, -3.7f, .9f, 7.2f, 7.5f);
            }
        }
        return LayerDefinition.create(mesh, 128, 128);
    }
}
