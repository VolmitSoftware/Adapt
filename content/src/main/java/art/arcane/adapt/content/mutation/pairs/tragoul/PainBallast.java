package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Kinetics, first ability: each hit Marrow Armor absorbs stores fall for your next mace smash, which
 * then lands as if you had fallen that much farther.
 */
public final class PainBallast extends PairAbility<PainBallast.Config> {
  private static final float SMASH_FALL = 1.5F;

  private final MarrowSpends spends = new MarrowSpends();
  private final Map<UUID, Ballast> stored = new ConcurrentHashMap<>();
  private final Map<UUID, FxAttach> gauges = new ConcurrentHashMap<>();

  public PainBallast(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    requires(TragoulMarrowArmor.ID);
    needs(PlatformNeed.item("mace"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksPerAbsorbByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().maxBlocksByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0 && MarrowSpends.level(player) > 0) {
      spends.before(player, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || spends.after(player, e) <= 0D) {
      return;
    }
    int level = getActiveLevel(player);
    long now = System.currentTimeMillis();
    Ballast held = stored.get(player.uuid());
    double before = held == null || held.until() < now ? 0D : held.blocks();
    double blocks = Math.min(byLevel(getConfig().maxBlocksByLevel, level),
        before + byLevel(getConfig().blocksPerAbsorbByLevel, level));
    stored.put(player.uuid(), new Ballast(blocks, now + getConfig().heldMillis));
    showGauge(player, blocks, byLevel(getConfig().maxBlocksByLevel, level));
  }

  /** The stored fall as a timed glyph counting blocks on the modded HUD, or the attached gauge elsewhere. */
  private void showGauge(PlayerRef player, double blocks, double max) {
    if (TragoulCues.registered() && HudStatus.capable(player.uuid())) {
      HudStatus.duration(player.uuid(), this, System.currentTimeMillis(), getConfig().heldMillis,
          (int) Math.ceil(blocks), (int) Math.ceil(max));
      return;
    }
    FxArgs args = FxArgs.builder().number("blocks", blocks).number("max", max)
        .integer("ticks", (int) (getConfig().heldMillis / 50L)).build();
    FxAttach gauge = gauges.get(player.uuid());
    if (gauge != null && gauge.active()) {
      gauge.update(args);
      return;
    }
    FxAttach started = Fx.attach(this, player, new FxCue(TragOulDeclarations.CUE_BALLAST, args), FxKind.FUNCTIONAL, player);
    if (started.active()) {
      gauges.put(player.uuid(), started);
    }
  }

  private void dropGauge(PlayerRef player) {
    if (TragoulCues.registered() && HudStatus.capable(player.uuid())) {
      HudStatus.clear(player.uuid(), this, HudGlyph.DURATION);
    }
    FxAttach gauge = gauges.remove(player.uuid());
    if (gauge != null) {
      gauge.end();
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || !stored.containsKey(player.uuid()) || player.fallDistance() <= SMASH_FALL || !holdingMace(player)
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    Ballast held = stored.remove(player.uuid());
    dropGauge(player);
    if (e == null || held == null || held.until() < System.currentTimeMillis()) {
      return Outcome.MISSED;
    }
    double fall = player.fallDistance();
    double extra = smashDamage(fall + held.blocks()) - smashDamage(fall);
    if (extra <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + extra);
    LivingRef target = use.target();
    if (target != null && TragoulCues.shock(target.location(), 1.2D + held.blocks() * 0.4D, 0.5D + held.blocks() * 0.1D,
        player)) {
      fx(target.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_ANVIL_LAND, 0.6F, 0.7F);
    } else if (target != null) {
      Looks.wave(this, target.location(), 0.3D, 1.2D, 10, new Rgb(230, 230, 234), FxKind.AESTHETIC, player);
      fx(target.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .sound(
Sounds.BLOCK_ANVIL_LAND, 0.6F, 0.7F);
    }
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    stored.clear();
    gauges.values().forEach(FxAttach::end);
    gauges.clear();
    super.unregister();
  }

  /** The bonus damage a mace smash deals for a fall: 4 per block for 3 blocks, 2 per block for 5 more, then 1. */
  static double smashDamage(double fall) {
    double blocks = Math.max(0D, fall);
    double first = Math.min(3D, blocks);
    double second = Math.min(5D, Math.max(0D, blocks - 3D));
    double rest = Math.max(0D, blocks - 8D);
    return (first * 4D) + (second * 2D) + rest;
  }

  private static boolean holdingMace(PlayerRef player) {
    return ItemKinds.isMace(player.inventory().mainHand());
  }

  private record Ballast(double blocks, long until) {
  }

  @ConfigDescription("Hits Marrow Armor absorbs add fall to your next mace smash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of fall each absorbed hit stores at levels 1, 2 and 3.", impact = "Higher values build the smash faster.")
    double[] blocksPerAbsorbByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Most stored fall at levels 1, 2 and 3, in blocks.", impact = "Higher values allow a bigger smash.")
    double[] maxBlocksByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "How long stored fall waits for a smash after the last absorbed hit, in milliseconds.", impact = "Higher values keep the stored fall longer.")
    long heldMillis = 30_000L;
  }
}
