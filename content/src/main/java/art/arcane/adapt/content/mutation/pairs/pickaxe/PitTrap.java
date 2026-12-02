package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Pickaxes leading Hunter, third ability: breaking the block under a hostile mob drops it into the hole slowed, and
 * starts a Blood Trail on it at any health.
 */
public final class PitTrap extends PairAbility<PitTrap.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public PitTrap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().slowTicksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    LivingRef occupant = occupant(player, e.block());
    if (occupant != null) {
      fire(player, occupant, e.block().center(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !target.isValid()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    target.addEffect(EffectInstance.of(SLOWNESS, byLevel(getConfig().slowTicksByLevel, use.level()), 1));
    HunterBloodTrail trail = PairAbility.owned(HunterBloodTrail.ID, HunterBloodTrail.class);
    if (trail != null && PickaxeSignals.active(HunterBloodTrail.ID, player) != null) {
      trail.wounds.mark(player, target, getConfig().trailTicks, getConfig().trailRange, getConfig().maxTrails);
    }
    cue(target.location(), new FxCue(PickaxesDeclarations.CUE_PIT_SNAP, FxArgs.EMPTY), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.DAMAGE_INDICATOR, 4, 0, 0.3D, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  private @Nullable LivingRef occupant(PlayerRef player, BlockRef block) {
    Loc top = block.center().add(0, 1D, 0);
    for (EntityRef entity : top.world().nearbyEntities(top.position(), 0.9D, 0.6D, 0.9D)) {
      if (entity instanceof LivingRef living && !(entity instanceof PlayerRef) && entity.has(EntityTrait.MONSTER)
          && entity.isValid() && entity.location().blockY() == block.y() + 1
          && Math.floor(entity.location().x()) == block.x() && Math.floor(entity.location().z()) == block.z()
          && canPVE(player, entity)) {
        return living;
      }
    }
    return null;
  }

  @ConfigDescription("Breaking the block under a hostile mob drops it in slowed and starts a Blood Trail on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the trapped mob is slowed at levels 1, 2 and 3.", impact = "Higher values hold it in the pit longer.")
    int[] slowTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Ticks the Blood Trail on a trapped mob lasts.", impact = "Higher values keep the trail longer.")
    long trailTicks = 200L;
    @ConfigDoc(value = "Blocks within which the trail can be followed.", impact = "Higher values track the mob farther.")
    double trailRange = 32D;
    @ConfigDoc(value = "Most Blood Trails a hunter keeps at once.", impact = "Higher values track more mobs.")
    int maxTrails = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
