package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.GlowColor;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Ranged, third ability: while you sneak with a bow drawn, Stealth Vision outlines the mobs in front of
 * you, along the line you aim, for you alone.
 */
public final class HuntersSightLine extends PairAbility<HuntersSightLine.Config> {
  private final ViewerGlows glows = new ViewerGlows("stealth_sight_line", 150);
  private final Map<UUID, Long> nextPulse = new ConcurrentHashMap<>();

  public HuntersSightLine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"));
    setInterval(100);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline() && (player.isSneaking() || glows.showing(player.uuid()))) {
        AdaptApi.scheduler().runEntity(player, () -> refresh(player));
      }
    }
  }

  private void refresh(PlayerRef player) {
    if (!drawing(player)) {
      if (glows.showing(player.uuid())) {
        glows.clear(player);
      }
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextPulse.get(player.uuid());
    if ((next != null && now < next) || getActiveLevel(player) <= 0) {
      return;
    }
    nextPulse.put(player.uuid(), now + getConfig().pulseMillis);
    boolean first = !glows.showing(player.uuid());
    Map<UUID, EntityRef> marks = marks(player, byLevel(getConfig().rangeByLevel, getActiveLevel(player)));
    glows.show(player, marks, GlowColor.GOLD);
    if (first && !marks.isEmpty()) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (!e.isSneaking()) {
      glows.clear(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    glows.clear(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    glows.clear(e.player());
    nextPulse.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.INSTANT;
  }

  private Map<UUID, EntityRef> marks(PlayerRef player, double range) {
    Map<UUID, EntityRef> marks = new LinkedHashMap<>();
    Loc eye = player.eyeLocation();
    Vec3 aim = eye.direction().normalize();
    for (EntityRef entity : StealthCore.nearbyEntities(player.location(), range,
        (EntityRef candidate) -> candidate instanceof MobRef)) {
      Vec3 to = entity.location().add(0, entity.height() * 0.5D, 0).position().subtract(eye.position());
      if (to.lengthSquared() <= range * range && to.lengthSquared() > 1.0E-4D
          && aim.dot(to.normalize()) >= getConfig().coneDot) {
        marks.put(entity.uuid(), entity);
        if (marks.size() >= getConfig().maxMarks) {
          break;
        }
      }
    }
    return marks;
  }

  private static boolean drawing(PlayerRef player) {
    ItemRef active = player.activeItem();
    return !player.isDead() && player.isSneaking() && player.isHandRaised() && active != null && ItemKinds.isRanged(active);
  }

  @Override
  public void unregister() {
    glows.close();
    nextPulse.clear();
    super.unregister();
  }

  @ConfigDescription("While you sneak with a bow drawn, the mobs you aim toward are outlined for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach in blocks of the outlines at levels 1, 2 and 3.", impact = "Higher values mark mobs farther away.")
    double[] rangeByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "How wide the aim cone is, as the lowest dot to a mob; 1 is a straight line.", impact = "Lower values mark mobs farther off your aim.")
    double coneDot = 0.8D;
    @ConfigDoc(value = "Most mobs outlined at once.", impact = "Bounds the outline work.")
    int maxMarks = 16;
    @ConfigDoc(value = "Time between two outline refreshes, in milliseconds.", impact = "Lower values follow your aim more closely.")
    long pulseMillis = 500L;
  }
}
