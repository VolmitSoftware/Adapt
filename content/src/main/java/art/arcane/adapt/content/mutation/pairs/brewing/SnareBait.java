package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Hunter, second ability: a lingering brew thrown onto your Hunter's Snare soaks into it, and when a
 * monster walks into the snare the cloud bursts out around it. Snares keep their places private, so the snare is
 * remembered where you set it, and a monster near a baited snare springs the bait.
 */
public final class SnareBait extends PairAbility<SnareBait.Config> {
  private final CloudFields clouds = new CloudFields();
  private static final double SOAK_REACH = 2D;
  private static final double TRIGGER = 1.5D;
  private static final double LINGERING_SHARE = 0.25D;
  private static final long SNARE_MILLIS = 600_000L;
  private static final int MAX_SNARES = 8;
  private final Map<UUID, List<Snare>> snares = new ConcurrentHashMap<>();

  public SnareBait(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"));
    setInterval(1000L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().widthByLevel, level), 0), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || e.clickedBlock() == null
        || e.clickedFace() == null || !HunterSnares.isSnareItem(e.item()) || getActiveLevel(player) <= 0
        || !snareUsed(e.item(), player.inventory().mainHand())) {
      return;
    }
    List<Snare> owned = snares.computeIfAbsent(player.uuid(), (UUID ignored) -> new ArrayList<>());
    synchronized (owned) {
      owned.removeIf((Snare snare) -> snare.until() < System.currentTimeMillis());
      if (owned.size() >= MAX_SNARES) {
        owned.remove(0);
      }
      owned.add(new Snare(e.clickedBlock().relative(e.clickedFace()).center(), System.currentTimeMillis() + SNARE_MILLIS, null));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    List<Snare> owned = thrower == null ? null : snares.get(thrower.uuid());
    if (owned == null || getActiveLevel(thrower) <= 0) {
      return;
    }
    Loc at = e.cloud().location();
    List<EffectInstance> bait = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(e.item())) {
      bait.add(Brews.stretched(effect, LINGERING_SHARE));
    }
    synchronized (owned) {
      for (int i = 0; i < owned.size(); i++) {
        Snare snare = owned.get(i);
        if (snare.bait() == null && snare.at().sameWorld(at) && snare.at().distance(at) <= SOAK_REACH) {
          owned.set(i, new Snare(snare.at(), snare.until(), List.copyOf(bait)));
          e.cloud().remove();
          baited(snare.at(), 1);
          return;
        }
      }
    }
  }

  @Override
  public boolean hasTickDemand() {
    return !snares.isEmpty();
  }

  @Override
  public void onTick() {
    for (Map.Entry<UUID, List<Snare>> entry : snares.entrySet()) {
      PlayerRef owner = AdaptApi.platform().host().player(entry.getKey());
      List<Snare> owned = entry.getValue();
      synchronized (owned) {
        owned.removeIf((Snare snare) -> snare.until() < System.currentTimeMillis());
        for (Snare snare : List.copyOf(owned)) {
          if (owner != null && snare.bait() != null) {
            AdaptApi.scheduler().runAt(snare.at(), () -> check(owner, snare));
          }
        }
      }
    }
  }

  private void check(PlayerRef owner, Snare snare) {
    for (EntityRef entity : snare.at().world().nearbyEntities(snare.at().position(), TRIGGER, TRIGGER, TRIGGER)) {
      if (entity instanceof LivingRef monster && entity.has(EntityTrait.MONSTER)) {
        fire(owner, null, snare.at(), false, new Sprung(snare, monster));
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Sprung sprung = context(Sprung.class);
    List<Snare> owned = sprung == null ? null : snares.get(use.player().uuid());
    if (owned == null) {
      return Outcome.MISSED;
    }
    synchronized (owned) {
      if (!owned.remove(sprung.snare())) {
        return Outcome.MISSED;
      }
    }
    double radius = byLevel(getConfig().widthByLevel, use.level()) / 2D;
    baited(sprung.snare().at(), 0);
    Loc at = sprung.monster().location();
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, 1.5D, radius)) {
      if (entity instanceof LivingRef living) {
        Brews.dose(this, use.player(), living, sprung.snare().bait());
      }
    }
    if (clouds.open(at, radius, 40, Rgb.of(0xA070C0), false).isEmpty()) {
      GearRigs.crown(this, at, 0.4D, radius, 0.6D, GearRigs.WITCH, 12, FxKind.AESTHETIC, use.player(), GearRigs.EVERYONE);
    }
    return Outcome.INSTANT;
  }

  /**
   * Hunter's Snare cancels every click it handles, so a set snare shows only as the snare item it used up; a denied
   * or failed click leaves the hand as it was.
   */
  private static boolean snareUsed(ItemRef clicked, ItemRef hand) {
    return hand == null || hand.isEmpty() || !HunterSnares.isSnareItem(hand) || hand.amount() < clicked.amount();
  }

  private static void baited(Loc snare, int value) {
    if (BrewingDeclarations.registered()) {
      HunterFidelity.SNARE.setState(snare.world().blockAt(snare), "baited", value);
    }
  }

  private record Snare(Loc at, long until, List<EffectInstance> bait) {
  }

  private record Sprung(Snare snare, LivingRef monster) {
  }

  @ConfigDescription("A lingering brew thrown on your snare bursts out around the monster that trips it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the burst at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more around the snare.")
    double[] widthByLevel = {2D, 3D, 4D};
  }
}
