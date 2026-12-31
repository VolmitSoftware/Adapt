package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeFeed;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaRetort;
import art.arcane.adapt.content.adaptation.sword.SwordBleed;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Nether leading Swords, first ability: sword hits while you burn open a Bloody Blade bleed whose pulses set the
 * target alight and can feed you as Blaze Leech does. Mutating Swords hands Bloody Blade over to Witherblade, so the
 * ability opens its own bleed with Bloody Blade's code.
 */
public final class EmberBleed extends PairAbility<EmberBleed.Config> {
  private static final Id MAGIC = Id.minecraft("magic");
  private final Map<UUID, Long> lastFeed = new ConcurrentHashMap<>();
  private final Map<UUID, Long> bleeding = new ConcurrentHashMap<>();
  private final Map<UUID, Long> lastBleed = new ConcurrentHashMap<>();
  private final SwordBleed bleed = new SwordBleed(this, (PlayerRef player, double dealt) -> { });

  public EmberBleed(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().igniteTicksByLevel, level) * 50L, 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().leechChanceByLevel, level), 0), 2);
  }

  /** The opening cut counts as a critical for other sword abilities. Vanilla criticals keep their own damage. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.NORMAL, ignoreCancelled = true)
  public void openingCut(EntityDamageByEntityEvent e) {
    if (e.damage() <= 0D || MAGIC.equals(e.damageType()) || CritMarks.isCritical(e)) {
      return;
    }
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isSword);
    if (hit == null || !NetherKit.burning(hit.attacker()) || !ready(hit.attacker(), System.currentTimeMillis())) {
      return;
    }
    e.setDamage(e.damage() * Math.max(1D, getConfig().openingMultiplier));
    CritMarks.mark(e);
  }

  private boolean ready(PlayerRef player, long now) {
    Long last = lastBleed.get(player.uuid());
    return last == null || now - last >= getConfig().bleedGapMillis;
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (MAGIC.equals(e.damageType())) {
      pulse(e);
      return;
    }
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isSword);
    if (hit == null || !NetherKit.burning(hit.attacker())) {
      return;
    }
    long now = System.currentTimeMillis();
    if (!ready(hit.attacker(), now)) {
      return;
    }
    if (bleed.start(hit.target(), hit.attacker(), getConfig().damagePerPulse, SwordBleed.procCount(getConfig().bleedMillis))) {
      lastBleed.put(hit.attacker().uuid(), now);
      bleeding.put(hit.target().uuid(), now + getConfig().bleedMillis + 500L);
    }
  }

  private void pulse(EntityDamageByEntityEvent e) {
    if (bleeding.isEmpty() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || target.uuid().equals(player.uuid()) || !NetherKit.burning(player) || getActiveLevel(player) <= 0) {
      return;
    }
    Long until = bleeding.get(target.uuid());
    if (until == null || until < System.currentTimeMillis()) {
      bleeding.remove(target.uuid());
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    NetherMagmaRetort.burn(target, byLevel(getConfig().igniteTicksByLevel, use.level()));
    cue(target, new FxCue(NetherDeclarations.Cues.EMBER_BLEED, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC,
        player,
        (FxEmitter fallback) -> {
        });
    long now = System.currentTimeMillis();
    Long last = lastFeed.get(player.uuid());
    if ((last == null || now - last >= getConfig().feedGapMillis)
        && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().leechChanceByLevel, use.level())) {
      lastFeed.put(player.uuid(), now);
      NetherBlazeFeed.feed(this, player, getConfig().foodRestore, getConfig().saturationRestore, getConfig().regenTicks, 0, false, target);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("While burning, your opening sword cut is a critical. Its bleed ignites the target and can feed you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage each bleed pulse deals.", impact = "Higher values make the bleed hurt more.")
    double damagePerPulse = 0.5D;
    @ConfigDoc(value = "How long a bleed lasts, in milliseconds.", impact = "Higher values give more pulses.")
    long bleedMillis = 2000L;
    @ConfigDoc(value = "Shortest time between two bleeds you open, in milliseconds.", impact = "Lower values bleed more targets.")
    long bleedGapMillis = 4000L;
    @ConfigDoc(value = "How long each pulse sets the target burning, in ticks, at levels 1, 2 and 3.", impact = "Higher values keep bleeding targets on fire longer.")
    int[] igniteTicksByLevel = {20, 40, 60};
    @ConfigDoc(value = "Chance a pulse feeds you as Blaze Leech does, at levels 1, 2 and 3.", impact = "Higher values feed you more often.")
    double[] leechChanceByLevel = {0.25D, 0.40D, 0.50D};
    @ConfigDoc(value = "Shortest time between two feeds, in milliseconds.", impact = "Lower values let fast pulses feed you more.")
    long feedGapMillis = 3000L;
    @ConfigDoc(value = "Hunger a feed restores.", impact = "Higher values fill you more.")
    double foodRestore = 1D;
    @ConfigDoc(value = "Saturation a feed restores.", impact = "Higher values keep you full longer.")
    double saturationRestore = 0.6D;
    @ConfigDoc(value = "Regeneration a feed gives, in ticks.", impact = "Higher values heal more.")
    int regenTicks = 40;
    @ConfigDoc(value = "Damage multiplier for opening cuts that were not already critical.", impact = "Higher values deal more damage on the opening cut.")
    double openingMultiplier = 1.5D;
  }
}
