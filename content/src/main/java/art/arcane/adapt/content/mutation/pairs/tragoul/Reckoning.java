package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * TragOul leading Chronos, first ability: when Second Chance rewinds you, every creature that hurt you during the time
 * you undid takes that damage back, and the blood reservoir returns to what it held at the rewind point.
 */
public final class Reckoning extends PairAbility<Reckoning.Config> {
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id BELL = Id.minecraft("block.bell.resonate");
  private static final Id BERRY_HURT = Id.minecraft("entity.player.hurt_sweet_berry_bush");
  private static final Rgb WHITE = new Rgb(255, 255, 255);
  private static final Rgb RED = new Rgb(170, 20, 20);

  private final Map<UUID, Deque<Hit>> ledger = new ConcurrentHashMap<>();
  private final Map<UUID, Hit> pending = new ConcurrentHashMap<>();
  private Subscription rewindHook = Subscription.NONE;

  public Reckoning(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bell"));
    requires(SecondChance.ID, CrimsonTide.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().returnShareByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    SecondChance chance = PairAbility.owned(SecondChance.ID, SecondChance.class);
    if (chance != null) {
      rewindHook = chance.observe((PlayerRef player, SecondChance.Return path, boolean landed) -> {
        if (!landed) {
          rewound(player, path);
        }
      });
    }
  }

  @Override
  public void unregister() {
    rewindHook.cancel();
    ledger.clear();
    pending.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void quit(PlayerQuitEvent e) {
    ledger.remove(e.player().uuid());
    pending.remove(e.player().uuid());
  }

  /**
   * Notes a hit before Second Chance's killing-blow save can cancel it. {@link #settled} drops it again when something
   * else cancelled the hit.
   */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void taken(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || !(e.finalDamage() > 0D)) {
      return;
    }
    LivingRef attacker = ThornsHits.attacker(e);
    if (attacker == null) {
      return;
    }
    long now = System.currentTimeMillis();
    CrimsonTide tide = ThornsHits.tide();
    Hit hit = new Hit(attacker.uuid(), e.finalDamage(), now, tide == null ? 0D : tide.blood(player));
    Deque<Hit> hits = ledger.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentLinkedDeque<>());
    hits.removeIf((Hit old) -> now - old.at() > getConfig().ledgerMillis);
    while (hits.size() >= getConfig().maxHits) {
      hits.pollFirst();
    }
    hits.addLast(hit);
    pending.put(player.uuid(), hit);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void settled(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Hit hit = pending.remove(player.uuid());
    Deque<Hit> hits = ledger.get(player.uuid());
    if (hit != null && hits != null && e.isCancelled()) {
      hits.remove(hit);
    }
  }

  private void rewound(PlayerRef player, SecondChance.Return path) {
    Deque<Hit> hits = ledger.remove(player.uuid());
    if (hits == null || getActiveLevel(player) <= 0) {
      return;
    }
    long to = Math.max(path.castAt(), System.currentTimeMillis());
    Map<UUID, Double> owed = new LinkedHashMap<>();
    double reservoir = -1D;
    for (Hit hit : hits) {
      if (hit.at() >= path.markAt() && hit.at() <= to) {
        owed.merge(hit.attacker(), hit.damage(), Double::sum);
        if (reservoir < 0D) {
          reservoir = hit.reservoir();
        }
      }
    }
    if (!owed.isEmpty()) {
      fire(player, null, path.departure(), false, new Rewind(path.departure(), owed, reservoir));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Rewind rewind = context(Rewind.class);
    PlayerRef player = use.player();
    if (rewind == null) {
      return Outcome.MISSED;
    }
    double share = byLevel(getConfig().returnShareByLevel, use.level());
    Loc from = rewind.departure();
    Map<UUID, LivingRef> near = nearby(player, from);
    List<Map.Entry<UUID, Double>> order = new ArrayList<>(rewind.owed().entrySet());
    order.sort(Map.Entry.<UUID, Double>comparingByValue(Comparator.reverseOrder()));
    sweep(player, from);
    int paid = 0;
    for (Map.Entry<UUID, Double> entry : order) {
      LivingRef target = near.get(entry.getKey());
      if (target == null || paid >= getConfig().maxCreatures) {
        continue;
      }
      double damage = target instanceof PlayerRef ? Math.min(getConfig().playerCap, entry.getValue() * share * getConfig().playerShare)
          : Math.min(getConfig().perCreatureCap, entry.getValue() * share);
      if (damage > 0D) {
        paid++;
        bill(player, target, damage, from);
      }
    }
    restore(player, rewind.reservoir());
    return paid > 0 ? Outcome.QUIET : Outcome.MISSED;
  }

  /** The creatures within range of the rewind's start that hurt the player, by id. */
  private Map<UUID, LivingRef> nearby(PlayerRef player, Loc from) {
    double reach = getConfig().rangeBlocks;
    Map<UUID, LivingRef> found = new HashMap<>();
    for (EntityRef entity : from.world().nearbyEntities(from.position(), reach, reach, reach)) {
      if (entity instanceof LivingRef living && !living.uuid().equals(player.uuid()) && living.isValid() && !living.isDead()
          && living.location().distanceSquared(from) <= reach * reach) {
        found.put(living.uuid(), living);
      }
    }
    return found;
  }

  private void bill(PlayerRef player, LivingRef target, double damage, Loc from) {
    boolean farmed = Mutations.farmed(player, target);
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!target.isValid() || target.isDead() || !AdaptationDamageTargets.allows(target, false)
          || !canDamageTarget(player, target)) {
        return;
      }
      double before = target.health();
      AbilityDamage.dealAs(target, damage, MAGIC, player);
      double lost = Math.max(0D, before - (target.isDead() ? 0D : target.health()));
      streak(player, target, from);
      AdaptApi.scheduler().runEntity(player, () -> feed(player, lost, farmed));
    });
  }

  private void feed(PlayerRef player, double lost, boolean farmed) {
    CrimsonTide tide = ThornsHits.tide();
    if (tide != null && lost > 0D && player.isOnline() && !player.isDead()) {
      tide.siphon(player, lost, farmed);
    }
  }

  /** Fills the reservoir back to {@code held}, the blood it held at the rewind point, never past its capacity. */
  private void restore(PlayerRef player, double held) {
    CrimsonTide tide = ThornsHits.tide();
    if (tide == null || held <= 0D) {
      return;
    }
    double missing = held - tide.blood(player);
    if (missing > 0D) {
      tide.fill(player, missing);
    }
  }

  private void sweep(PlayerRef player, Loc from) {
    Loc chest = from.add(0D, 1D, 0D);
    TragoulCues.play(this, chest, TragOulDeclarations.CUE_RECKONING, FxArgs.builder().integer("phase", 0).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx.dustRing(WHITE, 1.1D, 16, 1F).dustRing(RED, 0.7D, 10, 1F)
            .sound(BELL, 0.7F, 1.6F));
  }

  private void streak(PlayerRef player, LivingRef target, Loc from) {
    Loc contact = FxAnchors.contact(target, from);
    Loc chest = from.add(0D, 1D, 0D);
    FxArgs args = TragoulCues.toward(chest, contact).integer("phase", 1).build();
    TragoulCues.play(this, chest, TragOulDeclarations.CUE_RECKONING, args, FxPriority.TRAIL, player,
        (FxEmitter fx) -> fx.line(Particles.DUST, contact.x(), contact.y(), contact.z(), 8));
    TragoulCues.play(this, contact, TragOulDeclarations.CUE_RECKONING, FxArgs.builder().integer("phase", 2).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx.dustBurst(RED, 6, 0.3D, 1F).sound(BERRY_HURT, 0.6F, 1F));
  }

  private record Hit(UUID attacker, double damage, long at, double reservoir) {
  }

  private record Rewind(Loc departure, Map<UUID, Double> owed, double reservoir) {
  }

  @ConfigDescription("When Second Chance rewinds you, every creature that hurt you in the time you undid takes that damage back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the damage each attacker dealt that it takes back, at levels 1, 2 and 3.", impact = "Higher values make the bill bigger.")
    double[] returnShareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Most damage one creature takes back.", impact = "Higher values let a single heavy hitter pay more.")
    double perCreatureCap = 20D;
    @ConfigDoc(value = "Most damage one player takes back, after the player share.", impact = "Higher values make the bill hit players harder.")
    double playerCap = 8D;
    @ConfigDoc(value = "Share of a creature's bill a player attacker takes.", impact = "Higher values make players pay closer to mobs.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Most creatures billed by one rewind.", impact = "Higher values reach bigger crowds.")
    int maxCreatures = 12;
    @ConfigDoc(value = "How far from where you rewound from an attacker can stand and still be billed, in blocks.", impact = "Higher values reach attackers that backed off.")
    double rangeBlocks = 24D;
    @ConfigDoc(value = "Most hits kept in the ledger per player.", impact = "Higher values remember longer fights at more memory.")
    int maxHits = 128;
    @ConfigDoc(value = "Longest a hit stays in the ledger, in milliseconds.", impact = "Keep it above Second Chance's longest rewind window.")
    long ledgerMillis = 15_000L;
  }
}
