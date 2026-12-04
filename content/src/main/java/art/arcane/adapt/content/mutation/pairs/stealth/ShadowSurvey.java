package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Discovery, first ability: while Shadowmeld hides you, the chests and spawners around you are outlined
 * for you through walls, as Keen Eye shows them but all around you, and from level 2 the creatures near you are too.
 */
public final class ShadowSurvey extends PairAbility<ShadowSurvey.Config> {
  private static final Set<String> CACHES = Set.of("chest", "trapped_chest", "barrel", "spawner", "trial_spawner");
  private static final Rgb CACHE_GOLD = new Rgb(255, 200, 60);

  private final ViewerGlows glows = new ViewerGlows("stealth_shadow_survey", 140);
  private final Map<UUID, Long> nextPulse = new ConcurrentHashMap<>();
  private final Set<UUID> surveying = ConcurrentHashMap.newKeySet();

  public ShadowSurvey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("observer"));
    requires(StealthShadowmeld.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking()) {
      if (surveying.contains(player.uuid()) || glows.showing(player.uuid())) {
        stop(player);
      }
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextPulse.get(player.uuid());
    if (next != null && now < next) {
      return;
    }
    nextPulse.put(player.uuid(), now + getConfig().pulseMillis);
    int level = getActiveLevel(player);
    if (level <= 0 || !StealthKit.melded(player)) {
      stop(player);
      return;
    }
    if (surveying.add(player.uuid())) {
      fire(player, null, player.location(), false);
    } else {
      survey(player, level);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (!e.isSneaking()) {
      stop(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    stop(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    stop(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stop(e.player());
    nextPulse.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    return survey(use.player(), use.level()) > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private int survey(PlayerRef player, int level) {
    double radius = byLevel(getConfig().radiusByLevel, level);
    int shown = caches(player, radius);
    if (level >= getConfig().creaturesFromLevel) {
      Map<UUID, EntityRef> creatures = new LinkedHashMap<>();
      for (EntityRef entity : StealthCore.nearbyEntities(player.location(), radius,
          (EntityRef candidate) -> candidate instanceof LivingRef && !(candidate instanceof PlayerRef))) {
        creatures.put(entity.uuid(), entity);
        if (creatures.size() >= getConfig().maxMarks) {
          break;
        }
      }
      glows.show(player, creatures, GlowColor.WHITE);
      shown += creatures.size();
    }
    return shown;
  }

  private int caches(PlayerRef player, double radius) {
    Loc at = player.location();
    int chunks = (int) Math.ceil(radius / 16D);
    double radiusSquared = radius * radius;
    int shown = 0;
    for (int cx = at.chunkX() - chunks; cx <= at.chunkX() + chunks; cx++) {
      for (int cz = at.chunkZ() - chunks; cz <= at.chunkZ() + chunks; cz++) {
        if (!at.world().isChunkLoaded(cx, cz)) {
          continue;
        }
        for (BlockRef block : at.world().blockEntities(cx, cz)) {
          if (shown >= getConfig().maxMarks) {
            return shown;
          }
          Id type = block.type();
          if (type != null && type.isMinecraft() && CACHES.contains(type.path())
              && block.center().distanceSquared(at) <= radiusSquared) {
            if (!StealthFx.box(getId().toString(), player, block, CACHE_GOLD, getConfig().markerTicks)) {
              ViewerDisplayPort.current().showBlock(getId().toString(), "cache-" + block.x() + ":" + block.y() + ":" + block.z(),
                  player, block.location(), block.state(), CACHE_GOLD, getConfig().markerTicks);
            }
            shown++;
          }
        }
      }
    }
    return shown;
  }

  private void stop(PlayerRef player) {
    surveying.remove(player.uuid());
    glows.clear(player);
  }

  @Override
  public void unregister() {
    glows.close();
    nextPulse.clear();
    surveying.clear();
    ViewerDisplayPort.current().clearChannel(getId().toString());
    super.unregister();
  }

  @ConfigDescription("While Shadowmeld hides you, chests and spawners around you glow for you, and creatures from level 2.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach in blocks of the survey at levels 1, 2 and 3.", impact = "Higher values show caches farther away.")
    double[] radiusByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Level from which creatures are outlined too.", impact = "Lower values show creatures sooner.")
    int creaturesFromLevel = 2;
    @ConfigDoc(value = "Most chests, spawners or creatures shown at once.", impact = "Bounds the outline work.")
    int maxMarks = 32;
    @ConfigDoc(value = "How long a chest or spawner outline lasts, in ticks.", impact = "Keep it a little above the pulse time so outlines do not flicker.")
    int markerTicks = 50;
    @ConfigDoc(value = "Time between two surveys while melded, in milliseconds.", impact = "Lower values react faster but scan more.")
    long pulseMillis = 2_000L;
  }
}
