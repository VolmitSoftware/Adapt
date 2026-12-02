package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Seaborne, first ability: a servant raised in or beside water rises as a sea servant that swims fast
 * and breathes water; from level 2 it fights with a trident, and at level 3 its hits call Storm Strike lightning in
 * rain. It keeps its skeleton body: the pack can only raise skeletons.
 */
public final class DrownedRites extends ServantRaiseAbility<DrownedRites.Config> {
  private static final Id WATER = Id.minecraft("water");
  private static final Id TRIDENT = Id.minecraft("trident");
  private static final Id DOLPHINS_GRACE = Id.minecraft("dolphins_grace");
  private static final Id WATER_BREATHING = Id.minecraft("water_breathing");
  private static final int MAX_TRACKED = 256;

  private final Map<UUID, Integer> drowned = new ConcurrentHashMap<>();
  private final Map<UUID, Long> lastStrike = new ConcurrentHashMap<>();

  public DrownedRites(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, onOff(level >= getConfig().tridentLevel), 1);
    statLore(v, onOff(level >= getConfig().lightningLevel), 2);
  }

  @Override
  protected boolean ready(PlayerRef player) {
    Loc at = player.location();
    if (player.isInWater()) {
      return true;
    }
    BlockRef feet = player.world().blockAt(at);
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        for (int dy = -1; dy <= 0; dy++) {
          if (WATER.equals(feet.relative(dx, dy, dz).type())) {
            return true;
          }
        }
      }
    }
    return false;
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef servant = context(MobRef.class);
    if (servant == null || !servant.isValid()) {
      return Outcome.MISSED;
    }
    int level = use.level();
    servant.addEffect(EffectInstance.of(DOLPHINS_GRACE, getConfig().blessingTicks, 0).withParticles(false));
    servant.addEffect(EffectInstance.of(WATER_BREATHING, getConfig().blessingTicks, 0).withParticles(false));
    if (level >= getConfig().tridentLevel) {
      servant.setEquipment(EquipmentSlot.MAIN_HAND, AdaptApi.platform().host().items().create(TRIDENT));
      servant.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 0F);
    }
    if (drowned.size() >= MAX_TRACKED) {
      drowned.keySet().removeIf((UUID id) -> {
        EntityRef entity = AdaptApi.platform().host().entity(id);
        return entity == null || !entity.isValid() || entity.isDead();
      });
    }
    drowned.put(servant.uuid(), level);
    TragoulCues.layer(servant, LayerSpec.of(TragOulDeclarations.LAYER_SEA_SERVANT).value(level));
    TragoulCues.play(this, servant.location().add(0, 1D, 0), TragOulDeclarations.CUE_SEA_RISE, FxArgs.EMPTY,
        FxPriority.GAMEPLAY, use.player(), (FxEmitter fx) -> fx
            .burst(Particles.SPLASH, 16, 0.4D)
            .sound(Sounds.ENTITY_PLAYER_SPLASH, 0.7F, 0.8F));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onStrike(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof MobRef servant) || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    Integer level = drowned.get(servant.uuid());
    if (level == null || level < getConfig().lightningLevel || victim.isDead()) {
      return;
    }
    Loc at = victim.location();
    if (!at.world().isRainingAt(at.blockX(), at.blockY(), at.blockZ())) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = lastStrike.get(servant.uuid());
    if (last != null && now - last < getConfig().lightningCooldownMillis) {
      return;
    }
    if (lastStrike.size() >= MAX_TRACKED) {
      lastStrike.clear();
    }
    lastStrike.put(servant.uuid(), now);
    UUID ownerId = TragoulSkeletalServant.getServantOwnerId(servant);
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    at.world().strikeLightningEffect(at.position());
    if (owner != null) {
      HudStatus.cooldown(owner, this, getConfig().lightningCooldownMillis);
    }
    if (owner != null && canDamageTarget(owner, victim)) {
      AdaptApi.scheduler().runEntity(victim, () -> {
        if (victim.isValid() && !victim.isDead()) {
          victim.setNoDamageTicks(0);
          AbilityDamage.deal(victim, getConfig().lightningDamage, owner);
        }
      });
    }
  }

  @ConfigDescription("A servant raised by water swims and breathes water, takes a trident from level 2 and calls lightning in rain at level 3.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the sea servant's swimming and water breathing last.", impact = "Higher values keep the blessing for long lived servants.")
    int blessingTicks = 12_000;
    @ConfigDoc(value = "Lowest level at which the servant fights with a trident.", impact = "Lower values bring the trident sooner.")
    int tridentLevel = 2;
    @ConfigDoc(value = "Lowest level at which the servant's hits call lightning in rain.", impact = "Lower values bring the lightning sooner.")
    int lightningLevel = 3;
    @ConfigDoc(value = "Damage the lightning adds to the struck mob.", impact = "Higher values make storm hits deadlier.")
    double lightningDamage = 4D;
    @ConfigDoc(value = "Time between two lightning strikes of one servant, in milliseconds.", impact = "Higher values call lightning less often.")
    long lightningCooldownMillis = 3_000L;
  }
}
