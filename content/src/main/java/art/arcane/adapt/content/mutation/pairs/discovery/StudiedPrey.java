package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.hunter.HunterWounds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Hunter, first ability: hold an Insight look on a creature to mark it. A marked creature leaves a
 * Blood Trail from full health and takes more of your Field Notes bonus.
 */
public final class StudiedPrey extends PairAbility<StudiedPrey.Config> {
  private static final Rgb PREY = new Rgb(190, 30, 30);
  private final GazeTimer gaze = new GazeTimer();
  private final Map<UUID, Mark> marks = playerState();
  private final HunterWounds wounds = new HunterWounds(this, (PlayerRef hunter) -> {
  });

  public StudiedPrey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("name_tag"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(markMillis(level), 0), 1);
    statLore(v, Format.f(bonusMultiplier(level), 2) + "x", 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return super.hasTickDemand() || !wounds.isEmpty();
  }

  @Override
  public void onTick() {
    wounds.tick(getConfig().maxTracked, new HunterWounds.Style(0.06D, 30));
    long now = System.currentTimeMillis();
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> study(player));
      }
    }
  }

  private void study(PlayerRef player) {
    GazeTimer.Gaze look = gaze.look(player, getConfig().gazeRange);
    if (look == null || look.target() instanceof PlayerRef || look.heldMillis(System.currentTimeMillis()) < getConfig().studyMillis) {
      return;
    }
    Mark mark = marks.get(player.uuid());
    if (mark != null && mark.target().equals(look.target().uuid()) && mark.until() > System.currentTimeMillis()) {
      return;
    }
    fire(player, look.target(), null, false);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (marks.isEmpty() || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    PlayerRef attacker = SpeciesNotes.attacker(e.damager());
    Mark mark = attacker == null ? null : marks.get(attacker.uuid());
    if (mark == null || !mark.target().equals(victim.uuid()) || mark.until() < System.currentTimeMillis()) {
      return;
    }
    PlayerProfile data = getPlayer(attacker);
    if (data == null || !PairFinds.notesActive(attacker)) {
      return;
    }
    double extra = SpeciesNotes.bankedBonus(data, victim.type(), Double.MAX_VALUE) * (mark.multiplier() - 1D);
    if (extra > 0D) {
      e.setDamage(e.damage() + extra);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    gaze.forget(e.player().uuid());
    marks.remove(e.player().uuid());
    wounds.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long millis = markMillis(use.level());
    marks.put(player.uuid(), new Mark(target.uuid(), System.currentTimeMillis() + millis, bonusMultiplier(use.level())));
    wounds.mark(player, target, millis / 50L, getConfig().trailRange, getConfig().maxTracked);
    MarkViews.entity(getId().toString(), "prey", player, target, PREY, (int) (millis / 50L));
    return Outcome.lasting(target, (int) (millis / 50L));
  }

  @Override
  public void unregister() {
    wounds.clear();
    gaze.clear();
    super.unregister();
  }

  long markMillis(int level) {
    return Math.max(1000L, byLevel(getConfig().markMillisByLevel, level));
  }

  double bonusMultiplier(int level) {
    return Math.max(1D, byLevel(getConfig().bonusMultiplierByLevel, level));
  }

  private record Mark(UUID target, long until, double multiplier) {
  }

  @ConfigDescription("Hold an Insight look on a creature to mark it: it leaves a Blood Trail and takes more of your Field Notes bonus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you must hold the look to mark a creature, in milliseconds.", impact = "Lower values mark faster.")
    long studyMillis = 2000L;
    @ConfigDoc(value = "Farthest a creature can be studied from, in blocks.", impact = "Higher values mark from farther away.")
    double gazeRange = 24D;
    @ConfigDoc(value = "How long a mark lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the trail and bonus longer.")
    long[] markMillisByLevel = {10_000L, 20_000L, 30_000L};
    @ConfigDoc(value = "Field Notes bonus multiplier on a marked creature at levels 1, 2 and 3.", impact = "Higher values hit marked creatures harder.")
    double[] bonusMultiplierByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "How far the marked creature's trail can be followed, in blocks.", impact = "Higher values keep the trail visible from farther away.")
    double trailRange = 48D;
    @ConfigDoc(value = "Most trails kept at once on the server.", impact = "Lower values bound the trail work.")
    int maxTracked = 64;
  }
}
