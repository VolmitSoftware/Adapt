package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.hunter.HunterKit;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Hunter, third ability: a pickaxe hit on a hostile mob standing on natural stone or deepslate holds
 * it in place, then the stone under it cracks away on the next tick, dropping it into the hole slowed and starting a
 * Blood Trail on it at any health.
 */
public final class PitTrap extends PairAbility<PitTrap.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  /** Mobs a trap hit landed on, by the server tick of the hit; their knockback that tick is dropped. */
  private final Map<UUID, Long> trapped = new ConcurrentHashMap<>();

  public PitTrap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().slowTicksByLevel, level) * 50L, 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damage() <= 0 || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || target instanceof PlayerRef || !target.has(EntityTrait.MONSTER) || !target.isValid() || !target.isOnGround()
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || floor(player, target) == null || !canPVE(player, target)) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityKnockbackEvent e) {
    Long tick = trapped.get(e.entity().uuid());
    if (tick != null && tick == AdaptApi.platform().host().currentTick()) {
      e.setKnockback(Vec3.ZERO);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !target.isValid()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    trapped.put(target.uuid(), AdaptApi.platform().host().currentTick());
    PickaxeSignals.afterBore(player, () -> {
      trapped.remove(target.uuid());
      crack(player, target, level);
    });
    return Outcome.INSTANT;
  }

  /** Breaks the stone now under the mob as the player and, when it broke, slows and marks the mob. */
  private void crack(PlayerRef player, LivingRef target, int level) {
    if (!player.isOnline() || !target.isValid()) {
      return;
    }
    BlockRef below = floor(player, target);
    if (below == null || !BonusBreaks.canCharge(player.inventory().mainHand(), 1)) {
      return;
    }
    Id rock = below.type();
    BlockStateRef state = below.state();
    Id sound = state.breakSound();
    Loc mouth = below.center().add(0D, 0.5D, 0D);
    if (!BonusBreaks.breakBlock(player, below, 1)) {
      return;
    }
    target.addEffect(EffectInstance.of(SLOWNESS, byLevel(getConfig().slowTicksByLevel, level), 1));
    StalkersTrail stalkers = HunterKit.stalkers(player);
    HunterBloodTrail trail = PairAbility.owned(HunterBloodTrail.ID, HunterBloodTrail.class);
    if (stalkers != null) {
      stalkers.start(player, target, (int) getConfig().trailTicks);
    } else if (trail != null && PickaxeSignals.active(HunterBloodTrail.ID, player) != null) {
      trail.wounds.mark(player, target, getConfig().trailTicks, getConfig().trailRange, getConfig().maxTrails);
    }
    cue(mouth, new FxCue(PickaxesDeclarations.CUE_PIT_SNAP, FxArgs.builder().id("block", rock).id("sound", sound).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(state), 6, 0D, 0.05D, 0D, 0.4D, 0.05D)
            .particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), 2, 0D, 0.4D, 0D, 0.15D, 0D)
            .sound(sound, 0.6F, 0.8F));
  }

  /** The natural stone or deepslate under the mob's feet, never a placed block or the one the player stands on. */
  private static @Nullable BlockRef floor(PlayerRef player, LivingRef target) {
    BlockRef below = target.world().blockAt(target.location()).relative(0, -1, 0);
    BlockRef underPlayer = player.world().blockAt(player.location()).relative(0, -1, 0);
    if (!PickaxeSignals.boreStone(below.type()) || Mutations.farmed(below) || below.pos().equals(underPlayer.pos())) {
      return null;
    }
    return below;
  }

  @ConfigDescription("A pickaxe hit on a hostile mob on stone cracks the floor under it, dropping it in slowed with a Blood Trail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the trapped mob is slowed at levels 1, 2 and 3.", impact = "Higher values hold it in the pit longer.")
    int[] slowTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Ticks the Blood Trail on a trapped mob lasts.", impact = "Higher values keep the trail longer.")
    long trailTicks = 200L;
    @ConfigDoc(value = "Blocks within which the trail can be followed.", impact = "Higher values track the mob farther.")
    double trailRange = 32D;
    @ConfigDoc(value = "Most Blood Trails a hunter keeps at once.", impact = "Higher values track more mobs.")
    int maxTrails = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{9000L, 7000L, 5000L};
    }
  }
}
