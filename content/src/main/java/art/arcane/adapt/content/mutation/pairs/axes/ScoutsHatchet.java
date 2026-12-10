package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Axes leading Discovery, second ability: a thrown axe hit pins the creature's readout and where it is on your screen. */
public final class ScoutsHatchet extends PairAbility<ScoutsHatchet.Config> {
  private static final Rgb SCOUT = new Rgb(120, 200, 230);
  private static final String[] DIRECTIONS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};

  public ScoutsHatchet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/scouts_hatchet"), this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().readoutMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (!(impact.hitEntity() instanceof LivingRef target) || getActiveLevel(player) <= 0
        || !player.world().uid().equals(target.world().uid())) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    double range = byLevel(getConfig().rangeByLevel, use.level());
    if (target == null || target.location().distanceSquared(player.location()) > range * range) {
      return Outcome.MISSED;
    }
    int period = Math.max(1, getConfig().refreshTicks);
    int repeats = (int) Math.max(1L, byLevel(getConfig().readoutMillisByLevel, use.level()) / 50L / period);
    int lasting = repeats * period;
    AxesKit.mark(this, player, target, SCOUT, true, lasting);
    MarkPort marks = MarkPort.current();
    if (marks.renders(player)) {
      marks.pointer(getId().toString(), target.uuid().toString(), player, target.location(), MarkPort.Pointer.SCREEN_EDGE,
          MarkStyle.outline(SCOUT), lasting);
    }
    show(player, target);
    for (int i = 1; i < repeats; i++) {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (player.isOnline() && target.isValid() && !target.isDead()
            && target.world().uid().equals(player.world().uid())) {
          show(player, target);
        }
      }, (long) i * period);
    }
    return Outcome.INSTANT;
  }

  static String readout(PlayerRef viewer, LivingRef target) {
    Vec3 offset = target.location().position().subtract(viewer.location().position());
    double distance = Math.sqrt(offset.x() * offset.x() + offset.z() * offset.z());
    double armor = target.hasAttribute(Attributes.ARMOR) ? target.attributeValue(Attributes.ARMOR) : 0D;
    String name = target.customName() == null || target.customName().isEmpty()
        ? Format.capitalizeWords(target.type().path().replace('_', ' ')) : target.customName();
    StringBuilder line = new StringBuilder(64)
        .append(TextFormat.AQUA).append(name)
        .append(TextFormat.DARK_GRAY).append(" | ").append(TextFormat.RED).append("❤ ").append(TextFormat.WHITE)
        .append(Format.f(target.health(), 1)).append(TextFormat.GRAY).append('/').append(Format.f(target.maxHealth(), 1));
    if (armor > 0D) {
      line.append(TextFormat.DARK_GRAY).append(" | ").append(TextFormat.GRAY).append("armor ").append(TextFormat.WHITE)
          .append(Format.f(armor, 1));
    }
    return line.append(TextFormat.DARK_GRAY).append(" | ").append(TextFormat.YELLOW)
        .append(Format.f(distance, 0)).append(' ').append(direction(offset)).toString();
  }

  static String direction(Vec3 offset) {
    double yaw = Math.toDegrees(Math.atan2(-offset.x(), offset.z()));
    int index = (int) Math.floorMod(Math.round(yaw / 45D), 8L);
    return DIRECTIONS[index];
  }

  private void show(PlayerRef player, LivingRef target) {
    HudStatus.ambient(player, this, readout(player, target));
  }

  @ConfigDescription("A thrown axe hit keeps the creature's readout and its direction on your screen for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the readout stays at levels 1, 2 and 3, in milliseconds.", impact = "Higher values follow the target longer.")
    long[] readoutMillisByLevel = {6_000L, 10_000L, 15_000L};
    @ConfigDoc(value = "Farthest a hit counts at levels 1, 2 and 3, in blocks.", impact = "Higher values read longer throws.")
    double[] rangeByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Ticks between readout refreshes.", impact = "Lower values update the distance more smoothly, at more cost.")
    int refreshTicks = 10;
  }
}
