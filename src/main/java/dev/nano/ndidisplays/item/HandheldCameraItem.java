package dev.nano.ndidisplays.item;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.fml.DistExecutor;

import java.util.function.Consumer;

/** The camcorder: films what its holder looks at. Using it opens its settings. */
public class HandheldCameraItem extends Item {

    public HandheldCameraItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> dev.nano.ndidisplays.client.ClientHooks::openHandheldCamera);
        }
        return InteractionResultHolder.success(player.getItemInHand(hand));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            /**
             * Both hands on it and raised to the eye, following the head, so others see where it points.
             * Made right here, while the game is still loading: a pose added once anything has been drawn
             * is one the player model's own switch has no room for.
             */
            private final HumanoidModel.ArmPose shooting = HumanoidModel.ArmPose.create("NDIDISPLAYS_CAMCORDER", true, (model, entity, arm) -> {
                boolean right = arm == HumanoidArm.RIGHT;
                var holding = right ? model.rightArm : model.leftArm;
                var steadying = right ? model.leftArm : model.rightArm;
                float side = right ? 1.0F : -1.0F;
                holding.xRot = model.head.xRot - 1.45F;
                holding.yRot = model.head.yRot - 0.2F * side;
                holding.zRot = 0.0F;
                steadying.xRot = model.head.xRot - 1.35F;
                steadying.yRot = model.head.yRot + 0.6F * side;
                steadying.zRot = 0.0F;
            });

            @Override
            public HumanoidModel.ArmPose getArmPose(LivingEntity holder, InteractionHand hand, ItemStack stack) {
                return shooting;
            }
        });
    }
}
