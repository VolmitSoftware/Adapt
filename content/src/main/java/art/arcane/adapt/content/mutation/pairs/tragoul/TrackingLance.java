package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.HunterWounds;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/**
 * TragOul leading Hunter, first ability: a kill fires a Corpse Lance at the mob your Blood Trail follows instead of the
 * nearest one, as long as it is within reach of the corpse, and the hit renews its trail.
 */
public final class TrackingLance extends LanceAbility<TrackingLance.Config> {
  public TrackingLance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("target"));
    requires(HunterBloodTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Override
  protected boolean accepts(PlayerRef player, EntityDeathEvent death) {
    return LanceShots.level(player, HunterBloodTrail.ID) > 0;
  }

  @Override
  protected @Nullable LivingRef pick(PlayerRef player, int level, LivingRef corpse, Loc from, double range) {
    LivingRef prey = prey(player, corpse, from, byLevel(getConfig().reachByLevel, level));
    return prey != null ? prey : super.pick(player, level, corpse, from, range);
  }

  @Override
  protected void flight(PlayerRef player, int level, Bolt lance, LivingRef target) {
    Fx.attach(this, lance.entity(), FxCue.of(TragOulDeclarations.CUE_TRACKING_LANCE), FxKind.AESTHETIC, player);
  }

  @Override
  protected void landed(PlayerRef player, int level, EntityDeathEvent death, LivingRef target, boolean killed) {
    HunterWounds wounds = wounds(player);
    if (!killed && wounds != null) {
      wounds.mark(player, target, getConfig().renewTicks, byLevel(getConfig().reachByLevel, level),
          getConfig().maxTrails);
    }
  }

  private @Nullable LivingRef prey(PlayerRef player, LivingRef corpse, Loc from, double reach) {
    HunterWounds wounds = wounds(player);
    return wounds == null ? null : LanceShots.nearest(this, player, corpse, from, reach,
        (LivingRef living) -> wounds.trails(player.uuid(), living.uuid()));
  }

  /** The wounds the player's trails live in: Stalker's Trail's when it stands in for Blood Trail, else Blood Trail's. */
  private static @Nullable HunterWounds wounds(PlayerRef player) {
    StalkersTrail stalkers = PairAbility.owned(StalkersTrail.ID, StalkersTrail.class);
    if (stalkers != null && stalkers.isEnabled() && stalkers.getActiveLevel(player) > 0) {
      return stalkers.wounds;
    }
    HunterBloodTrail trail = PairAbility.owned(HunterBloodTrail.ID, HunterBloodTrail.class);
    return trail == null || !trail.isEnabled() ? null : trail.wounds;
  }

  @ConfigDescription("Kills fire a lance at the mob your Blood Trail follows, and the hit renews its trail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from the corpse a trailed mob may be at levels 1, 2 and 3.", impact = "Higher values let the lance chase trails further.")
    double[] reachByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Ticks a lance hit renews the trail for.", impact = "Higher values keep the trail fresh longer.")
    long renewTicks = 200L;
    @ConfigDoc(value = "Most trails Blood Trail keeps when a lance renews one.", impact = "Lower values cap tracking work.")
    int maxTrails = 64;

    public Config() {
      cooldownMillisByLevel = chainSpacing();
    }
  }
}
