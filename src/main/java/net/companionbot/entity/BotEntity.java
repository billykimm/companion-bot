package net.companionbot.entity;

import net.companionbot.ai.BotBrain;
import net.companionbot.ai.BotManager;
import net.companionbot.ai.TaskType;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.World;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.boss.WitherEntity;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

import java.util.*;

/**
 * The Bot Entity — your in-game companion.
 * Spawns as a player-like mob with full pathfinding, parkour, PvP, and mining AI.
 */
public class BotEntity extends MobEntity {

    public static final EntityType<BotEntity> BOT_ENTITY_TYPE = Registry.register(
        Registries.ENTITY_TYPE,
        Identifier.of("companion-bot", "bot"),
        FabricEntityTypeBuilder.create(SpawnGroup.CREATURE, BotEntity::new)
            .dimensions(EntityDimensions.fixed(0.6f, 1.8f))
            .build()
    );

    // The AI brain controlling this bot
    private BotBrain brain;
    // The player who owns this bot
    private UUID ownerUuid;
    // Bot inventory (36 slots like a player)
    private final BotInventory inventory;

    // Movement tick counters
    private int pathRecalcCooldown = 0;
    private int attackCooldown = 0;
    private int parkourCooldown = 0;

    // Combat state
    private LivingEntity combatTarget;
    private boolean isSprinting = false;
    private boolean isJumping = false;

    public BotEntity(EntityType<? extends BotEntity> entityType, World world) {
        super(entityType, world);
        this.inventory = new BotInventory(this);
        this.setCustomName(Text.literal("Companion"));
        this.setCustomNameVisible(true);
        // Bots don't despawn
        this.setPersistent();
    }

    public static DefaultAttributeContainer createBotAttributes() {
        return MobEntity.createMobAttributes()
            .add(EntityAttributes.GENERIC_MAX_HEALTH, 20.0)
            .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.287)  // Player walk speed
            .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 5.0)      // Same as player fist... we'll use weapon damage
            .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 64.0)      // Long range for pathfinding
            .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.0)
            .add(EntityAttributes.GENERIC_ATTACK_SPEED, 4.0);       // Player attack speed
    }

    public static void register() {
        // Attributes are registered via Fabric
        CompanionBotMod.LOGGER.info("Bot entity type registered");
    }

    @Override
    protected void initGoals() {
        // We handle goals manually through the BotBrain state machine
        // But we add a basic wander goal as fallback
        this.goalSelector.add(0, new BotThinkGoal(this));
    }

    // ==================== TICK LOOP ====================

    @Override
    public void tick() {
        super.tick();

        if (this.brain == null) {
            this.brain = BotManager.getInstance().getBrain(this);
            if (this.brain == null) return;
        }

        // Tick the brain — this drives all bot behavior
        brain.tick();

        // Cooldowns
        if (pathRecalcCooldown > 0) pathRecalcCooldown--;
        if (attackCooldown > 0) attackCooldown--;
        if (parkourCooldown > 0) parkourCooldown--;

        // Regenerate health like a player
        if (this.getHealth() < this.getMaxHealth() && this.age % 80 == 0) {
            this.heal(1.0f);
        }

        // Handle combat target tracking
        if (brain.getCurrentTask() == TaskType.PVP && combatTarget != null) {
            if (combatTarget.isDead() || !combatTarget.isAlive()) {
                combatTarget = null;
                brain.finishCurrentTask();
            }
        }
    }

    // ==================== INTERACTION ====================

    @Override
    public ActionResult interactMob(PlayerEntity player, Hand hand) {
        if (player.getUuid().equals(ownerUuid)) {
            // Owner right-click: toggle follow mode
            if (brain != null) {
                if (brain.getCurrentTask() == TaskType.FOLLOW) {
                    brain.setIdle();
                    player.sendMessage(Text.literal("§7[Bot] §fWaiting here."), false);
                } else {
                    brain.setTask(TaskType.FOLLOW, player.getName().getString());
                    player.sendMessage(Text.literal("§7[Bot] §aFollowing you!"), false);
                }
            }
            return ActionResult.SUCCESS;
        }
        return ActionResult.PASS;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        boolean damaged = super.damage(source, amount);

        // If we're hit by something and in PvP mode, fight back
        if (damaged && brain != null && source.getAttacker() instanceof LivingEntity attacker) {
            if (brain.getCurrentTask() == TaskType.PVP || brain.getCurrentTask() == TaskType.FOLLOW) {
                setCombatTarget(attacker);
                if (brain.getCurrentTask() != TaskType.PVP) {
                    brain.setTask(TaskType.PVP, attacker.getName().getString());
                }
            }
        }
        return damaged;
    }

    // ==================== COMMANDS ====================

    public void setOwner(UUID uuid) {
        this.ownerUuid = uuid;
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public Optional<PlayerEntity> getOwner() {
        if (ownerUuid == null || getWorld().isClient()) return Optional.empty();
        return Optional.ofNullable(((ServerWorld) getWorld()).getServer().getPlayerManager().getPlayer(ownerUuid));
    }

    public BotBrain getBrain() {
        return brain;
    }

    public BotInventory getBotInventory() {
        return inventory;
    }

    public void setCombatTarget(LivingEntity target) {
        this.combatTarget = target;
    }

    public LivingEntity getCombatTarget() {
        return combatTarget;
    }

    public void setPathRecalcCooldown(int ticks) {
        this.pathRecalcCooldown = ticks;
    }

    public boolean canRecalcPath() {
        return pathRecalcCooldown <= 0;
    }

    public boolean canAttack() {
        return attackCooldown <= 0;
    }

    public void setAttackCooldown(int ticks) {
        this.attackCooldown = ticks;
    }

    public boolean canParkour() {
        return parkourCooldown <= 0;
    }

    public void setParkourCooldown(int ticks) {
        this.parkourCooldown = ticks;
    }

    // ==================== NBT ====================

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        if (ownerUuid != null) nbt.putUuid("Owner", ownerUuid);
        inventory.writeToNbt(nbt);
        if (brain != null) brain.writeToNbt(nbt);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.containsUuid("Owner")) ownerUuid = nbt.getUuid("Owner");
        inventory.readFromNbt(nbt);
        // Brain will be re-initialized on tick
    }

    @Override
    public boolean cannotDespawn() {
        return true;  // Bots never despawn
    }

    @Override
    public boolean isPushable() {
        return true;
    }

    // ==================== BOT THINK GOAL ====================

    /**
     * The main tick-driven goal that delegates to the BotBrain.
     */
    static class BotThinkGoal extends Goal {
        private final BotEntity bot;

        BotThinkGoal(BotEntity bot) {
            this.bot = bot;
        }

        @Override
        public boolean canStart() {
            return bot.getBrain() != null;
        }

        @Override
        public boolean shouldContinue() {
            return true; // Always thinking
        }

        @Override
        public void tick() {
            // Brain handles everything via BotEntity.tick()
            // This goal just ensures the goal selector keeps us active
        }
    }
}
