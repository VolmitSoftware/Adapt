package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedIronFists;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Unarmed, second ability: Whetstone Ritual done with a bare hand hones your knuckles, and while they
 * are honed or a sword sharpening runs, Iron Fists hits harder.
 */
public final class HonedKnuckles extends PairAbility<HonedKnuckles.Config> {
  /** When each player's bare-hand honing runs out. */
  final Map<UUID, Long> honedUntil = new ConcurrentHashMap<>();

  public HonedKnuckles(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
    requires(UnarmedIronFists.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.f(byLevel(getConfig().bonusByLevel, level), 1), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef held = player.inventory().mainHand();
    if (getActiveLevel(player) <= 0 || !Honing.freshGrindstoneClick(e) || (held != null && !held.isEmpty())
        || SwordsKit.level(player, UnarmedIronFists.ID) <= 0) {
      return;
    }
    SwordsWhetstoneRitual ritual = Honing.ritual();
    if (ritual != null && Honing.ritualLevel(player) > 0 && Honing.ready(ritual, player, getConfig().ritualCooldownMillis)
        && player.level() >= getConfig().xpLevelCost) {
      fire(player, null, e.clickedBlock().center(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    honedUntil.remove(e.player().uuid());
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    AttackContext attack = resolveAttackContext(e);
    if (attack == null) {
      return;
    }
    PlayerRef player = attack.attacker();
    SwordsWhetstoneRitual ritual = Honing.ritual();
    if (ritual == null || ItemKinds.isTool(player.inventory().mainHand()) || ItemKinds.isTool(player.inventory().offHand())
        || !(honed(player) || ritual.sharpened(player)) || SwordsKit.level(player, UnarmedIronFists.ID) <= 0) {
      return;
    }
    fire(player, null, e.entity().location(), false, e);
  }

  private boolean honed(PlayerRef player) {
    return honedUntil.getOrDefault(player.uuid(), 0L) >= System.currentTimeMillis();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent click = context(PlayerInteractEvent.class);
    if (click != null) {
      return hone(use.player(), click);
    }
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + byLevel(getConfig().bonusByLevel, use.level()));
    SwordsWhetstoneRitual.glint(use.player(), 40, 1);
    cue(e.entity().location().add(0, 1, 0), new FxCue(SwordsPairCues.HONED_KNUCKLES, FxArgs.builder().vector("direction", use.player().location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> emitter
        .particle(Particles.CRIT, 4, 0, 0, 0, 0.2D, 0.05D));
    return Outcome.INSTANT;
  }

  /** The bare-hand ritual: pays the ritual's price and hones the knuckles for the ritual's time. */
  private Outcome hone(PlayerRef player, PlayerInteractEvent click) {
    SwordsWhetstoneRitual ritual = Honing.ritual();
    int ritualLevel = Honing.ritualLevel(player);
    if (ritual == null || ritualLevel <= 0) {
      return Outcome.MISSED;
    }
    click.setCancelled(true);
    player.giveExpLevels(-getConfig().xpLevelCost);
    ritual.ritualCooldown.mark(player.uuid(), getConfig().ritualCooldownMillis);
    int ticks = ritual.getBuffDurationTicks(ritualLevel);
    long now = System.currentTimeMillis();
    honedUntil.put(player.uuid(), now + (ticks * 50L));
    HudStatus.duration(player.uuid(), this, now, ticks * 50L);
    ritual.ritualFx(player, ritualLevel);
    SwordsWhetstoneRitual.glint(player, ticks, 1);
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("Whetstone Ritual done with a bare hand, or a sharpened sword, makes your Iron Fists hits deal extra damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage added to an Iron Fists hit at levels 1, 2 and 3.", impact = "Higher values make honed fists hit harder.")
    double[] bonusByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Experience levels one bare-hand honing costs; Whetstone Ritual's default cost.", impact = "Higher values make each honing cost more.")
    int xpLevelCost = 2;
    @ConfigDoc(value = "Time before the next sharpening of any kind, in milliseconds; Whetstone Ritual's default delay.", impact = "Higher values force more downtime between sharpenings.")
    long ritualCooldownMillis = 60_000L;
  }
}
