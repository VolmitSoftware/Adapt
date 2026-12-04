package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;

/** Seaborne leading Agility, third ability: in rain, an Air Dash that ends near a mob calls Storm Strike's lightning on it. */
public final class ThunderDash extends PairAbility<ThunderDash.Config> {
  private static final Id LISTENER = Id.adapt("seaborne/thunder_dash");

  public ThunderDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lightning_rod"));
    requires(SeaborneStormStrike.ID, AgilityAirDash.ID);
    MotionGrant.of(AgilityMotionIds.KERNEL_AIR_DASH).onAct(LISTENER, this::dashed);
    MotionGrant.of(AgilityMotionIds.KERNEL_SKYRUNNER).onAct(LISTENER, this::dashed);
  }

  private void dashed(PlayerRef player, MotionResult result) {
    if (result.cue() == null || !AgilityMotionIds.CUE_DASH.equals(result.cue().id()) || !armed(player)) {
      return;
    }
    watch(player);
  }

  private boolean armed(PlayerRef player) {
    return getActiveLevel(player) > 0 && SeaborneWet.isRainingOn(player) && SeaborneKit.stormLevel(player) > 0
        && SeaborneKit.level(player, AgilityAirDash.ID) > 0;
  }

  private static boolean predicted(PlayerRef player) {
    return MotionGrant.live() && (MotionGrant.of(AgilityMotionIds.KERNEL_AIR_DASH).granted(player.uuid())
        || MotionGrant.of(AgilityMotionIds.KERNEL_SKYRUNNER).granted(player.uuid()));
  }

  private void watch(PlayerRef player) {
    SeaborneKit.followJet(player, getConfig().watchTicks, (int tick) -> {
      for (LivingRef mob : SeaborneKit.around(player, player.location(), getConfig().reach)) {
        if (!(mob instanceof PlayerRef) && SeaborneKit.strikeable(player, mob) && canDamageTarget(player, mob)) {
          fire(player, mob, mob.location(), false);
          return false;
        }
      }
      return true;
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.LEFT_CLICK_AIR || player.isOnGround() || predicted(player) || !armed(player)) {
      return;
    }
    SeaborneKit.followJet(player, getConfig().watchTicks, (int tick) -> {
      if (tick == 1 && player.velocity().lengthSquared() < getConfig().dashSpeed * getConfig().dashSpeed) {
        return false;
      }
      for (LivingRef mob : SeaborneKit.around(player, player.location(), getConfig().reach)) {
        if (!(mob instanceof PlayerRef) && SeaborneKit.strikeable(player, mob) && canDamageTarget(player, mob)) {
          fire(player, mob, mob.location(), false);
          return false;
        }
      }
      return true;
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    SeaborneKit.bolt(player, target, SeaborneKit.stormDamage(player) * byLevel(getConfig().damageShareByLevel, use.level()));
    cue(target.location().add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.THUNDER_DASH_STRIKE, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .burst(Particles.ELECTRIC_SPARK, 12, 0.4D)
        .sound(Sounds.ITEM_TRIDENT_THUNDER, 0.4F, 1.5F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("In rain, an Air Dash that ends within reach of a mob calls Storm Strike's lightning down on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Storm Strike's damage the bolt deals at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Distance in blocks from the dash's end at which a mob is struck.", impact = "Higher values strike mobs farther away.")
    double reach = 2D;
    @ConfigDoc(value = "Ticks after the dash that a mob can still be reached.", impact = "Higher values cover longer dashes.")
    int watchTicks = 10;
    @ConfigDoc(value = "Speed in blocks per tick that marks the click as a dash.", impact = "Lower values count weaker dashes.")
    double dashSpeed = 0.6D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 12_000L};
    }
  }
}
