package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Golemancy leading Stealth, third ability: while you are Shadowmelded, golems following you are hidden too. */
public final class SharedShadow extends PairAbility<SharedShadow.Config> {
  private final Map<UUID, Map<UUID, MobRef>> hidden = new ConcurrentHashMap<>();
  private final Set<UUID> shaded = ConcurrentHashMap.newKeySet();

  public SharedShadow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
    requires(StealthShadowmeld.ID);
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemsByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return !hidden.isEmpty() || super.hasTickDemand();
  }

  @Override
  public void unregister() {
    for (UUID owner : List.copyOf(hidden.keySet())) {
      reveal(owner, Map.of());
    }
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0 && melded(player) && requirementsMet(player)) {
      fire(player, null, player.location(), false);
    } else if (hidden.containsKey(player.uuid())) {
      reveal(player.uuid(), Map.of());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    reveal(e.player().uuid(), Map.of());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    for (EntityRef entity : e.entities()) {
      if (!(entity instanceof MobRef)) {
        continue;
      }
      if (e.phase() == ChunkEntitiesEvent.Phase.UNLOAD) {
        if (shaded.remove(entity.uuid())) {
          HiddenGolems.show(entity, HiddenGolems.INVISIBLE);
        }
      } else {
        HiddenGolems.restore(entity);
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (!e.isCancelled() && e.target() != null && shaded.contains(e.target().uuid())) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    Loc at = owner.location();
    List<GolemHandle> followers = Golems.near(owner, getConfig().followRadius,
        (GolemHandle h) -> h.state().mode() == GolemMode.FOLLOW);
    followers.sort(Comparator.comparingDouble((GolemHandle h) -> h.entity().location().distanceSquared(at)));
    Map<UUID, MobRef> now = new HashMap<>();
    for (GolemHandle golem : followers.subList(0, Math.min(followers.size(), byLevel(getConfig().golemsByLevel, use.level())))) {
      MobRef body = golem.entity();
      now.put(body.uuid(), body);
      shaded.add(body.uuid());
      AdaptApi.scheduler().runEntity(body, () -> {
        HiddenGolems.hide(body, HiddenGolems.INVISIBLE);
        LayerPort.current().show(body, LayerSpec.of(GolemancyDeclarations.LAYER_GHOSTED).onlyFor(owner));
      });
    }
    boolean first = !hidden.containsKey(owner.uuid());
    reveal(owner.uuid(), now);
    if (now.isEmpty()) {
      return Outcome.MISSED;
    }
    hidden.put(owner.uuid(), now);
    return first ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Shadowmeld's own meld, or the unseen invisible sneak Umbral Form gives a mutated player in its place. */
  private static boolean melded(PlayerRef player) {
    return StealthShadowmeld.isMelded(player) || (player.isSneaking() && player.isInvisible());
  }

  /** Shows every golem hidden for {@code owner} that is not in {@code keep}. */
  private void reveal(UUID owner, Map<UUID, MobRef> keep) {
    Map<UUID, MobRef> before = hidden.remove(owner);
    if (before == null) {
      return;
    }
    for (Map.Entry<UUID, MobRef> entry : before.entrySet()) {
      if (!keep.containsKey(entry.getKey())) {
        MobRef body = entry.getValue();
        shaded.remove(entry.getKey());
        AdaptApi.scheduler().runEntity(body, () -> {
          HiddenGolems.show(body, HiddenGolems.INVISIBLE);
          LayerPort.current().hide(body, GolemancyDeclarations.LAYER_GHOSTED);
        });
      }
    }
  }

  @ConfigDescription("While you are Shadowmelded, golems following you are hidden too and mobs do not target them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most following golems hidden with you at levels 1, 2 and 3.", impact = "Higher values hide more of your escort.")
    int[] golemsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks from you within which a following golem is hidden.", impact = "Higher values hide golems that lag further behind.")
    double followRadius = 16D;
  }
}
