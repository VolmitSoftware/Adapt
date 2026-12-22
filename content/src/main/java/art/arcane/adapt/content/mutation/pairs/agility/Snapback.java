package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agility leading Chronos, second ability: swap hands without sneaking soon after an air dash and you snap back to
 * where the dash began, and every creature you hit since the dash takes a share of that damage again as an echo.
 * Sneak and swap hands stays Second Chance's rewind.
 */
public final class Snapback extends PairAbility<Snapback.Config> {
  private static final Id CUE_AFTERIMAGE = Id.adapt("agility/echo_dash");
  private static final Id CUE_ECHO = Id.adapt("agility/snapback");
  private static final Id OWNER = Id.adapt("agility/snapback");
  private final Map<UUID, Opening> openings = playerState();
  private final Set<UUID> echoing = ConcurrentHashMap.newKeySet();

  public Snapback(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    AgilityDash.onDash(OWNER, this::dashed);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().echoShareByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().echoCap, 0), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  /** Only the latest dash counts: its start becomes the return spot and the hit ledger starts empty. */
  private void dashed(AgilityDash.DashStart start) {
    PlayerRef player = start.player();
    if (isRuntimeRegistered() && getActiveLevel(player) > 0) {
      openings.put(player.uuid(), new Opening(player.location(), AgilityMoves.now(), new ConcurrentHashMap<>()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || openings.isEmpty() || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    PlayerRef attacker = attacker(e.damager());
    Opening opening = attacker == null ? null : openings.get(attacker.uuid());
    if (opening == null || echoing.contains(attacker.uuid()) || target.uuid().equals(attacker.uuid())
        || !open(attacker, opening) || e.finalDamage() <= 0D) {
      return;
    }
    opening.hits().merge(target.uuid(), new Hit(target, e.finalDamage()),
        (Hit was, Hit now) -> new Hit(target, was.dealt() + now.dealt()));
  }

  private static @Nullable PlayerRef attacker(EntityRef damager) {
    if (damager instanceof PlayerRef player) {
      return player;
    }
    if (damager instanceof ProjectileRef shot && shot.shooter() instanceof PlayerRef shooter) {
      return shooter;
    }
    return null;
  }

  private boolean open(PlayerRef player, Opening opening) {
    int level = getActiveLevel(player);
    return level > 0 && AgilityMoves.now() - opening.dashedAt() <= byLevel(getConfig().windowMillisByLevel, level) / 50L;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    Opening opening = openings.get(player.uuid());
    if (e.isCancelled() || player.isSneaking() || opening == null || !open(player, opening)) {
      return;
    }
    fire(player, null, opening.start(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerSwapHandItemsEvent e = context(PlayerSwapHandItemsEvent.class);
    PlayerRef player = use.player();
    Opening opening = openings.get(player.uuid());
    Loc from = player.location();
    if (e == null || opening == null || !opening.start().sameWorld(from)) {
      return Outcome.MISSED;
    }
    Loc arrival = RiftBlink.admitPredicted(this, player, from, from.withPosition(opening.start().position()));
    if (arrival == null || !RiftBlinkPath.isSafeDestination(arrival, player.height())) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    openings.remove(player.uuid(), opening);
    Vec3 crossed = arrival.position().subtract(from.position());
    if (!MotionPush.blink(player, crossed)) {
      RiftTeleports.blinking(player, arrival);
      player.teleport(arrival, TeleportCause.PLUGIN);
    }
    player.setVelocity(Vec3.ZERO);
    player.setFallDistance(0F);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Vec3 back = from.position().subtract(arrival.position());
    cue(arrival, new FxCue(CUE_AFTERIMAGE, FxArgs.builder().number("dx", back.x()).number("dy", back.y())
        .number("dz", back.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .line(Particles.dust(SkillMaterial.AGILITY_AIR, 0.7F), back.x(), back.y() + 1D, back.z(),
            Math.max(2, (int) Math.ceil(back.length() * 2D)))
        .sound(Sounds.BLOCK_BELL_RESONATE, 0.6F, 1.6F));
    echo(player, opening, use.level(), arrival);
    return Outcome.QUIET;
  }

  /** Each creature hit since the dash takes its share again; players take a smaller, lower-capped share. */
  private void echo(PlayerRef player, Opening opening, int level, Loc arrival) {
    List<Hit> hits = new ArrayList<>(opening.hits().values());
    int order = 0;
    echoing.add(player.uuid());
    try {
      for (Hit hit : hits) {
        LivingRef target = hit.target();
        if (!target.isValid() || target.isDead() || !target.location().sameWorld(arrival)
            || getActiveDamageLevel(player, target) <= 0) {
          continue;
        }
        boolean rival = target instanceof PlayerRef;
        double amount = rival ? Math.min(hit.dealt() * getConfig().playerEchoShare, getConfig().playerEchoCap)
            : Math.min(hit.dealt() * byLevel(getConfig().echoShareByLevel, level), getConfig().echoCap);
        if (amount <= 0D) {
          continue;
        }
        target.damage(amount, player);
        Loc at = FxAnchors.contact(target, arrival);
        boolean accent = order < Signature.ACCENT_CAP;
        cue(at, new FxCue(CUE_ECHO, FxArgs.builder().integer("order", order).number("height", target.height()).build()),
            FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
              fx.dustBurst(SkillMaterial.CHRONOS_BRASS, 6, 0.3D, 0.8F);
              if (accent) {
                fx.sound(Sounds.BLOCK_AMETHYST_BLOCK_HIT, 0.4F, 1.4F);
              }
            });
        order++;
      }
    } finally {
      echoing.remove(player.uuid());
    }
    if (order > 0) {
      addStat(player, "agility.snapback.echoes", order);
    }
  }

  private record Opening(Loc start, long dashedAt, Map<UUID, Hit> hits) {
  }

  private record Hit(LivingRef target, double dealt) {
  }

  @ConfigDescription("Swap hands soon after an air dash to snap back to its start; the hits you landed strike again.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time after an air dash a swap still snaps back, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave longer to land hits first.")
    long[] windowMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Share of the damage dealt since the dash that echoes on each creature, at levels 1, 2 and 3.", impact = "Higher values hit harder on the return.")
    double[] echoShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most echo damage one creature takes.", impact = "Higher values let bigger hits echo in full.")
    double echoCap = 20D;
    @ConfigDoc(value = "Share of the damage dealt that echoes on a player, at every level.", impact = "Higher values hit players harder.")
    double playerEchoShare = 0.5D;
    @ConfigDoc(value = "Most echo damage one player takes.", impact = "Higher values let bigger hits on players echo.")
    double playerEchoCap = 6D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
