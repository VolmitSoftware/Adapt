package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crafting leading Axes, first ability: a Worldsplitter throw takes the other axes you crafted on your hotbar with it,
 * fanned around your aim, each a full throw that smashes where it lands and comes back to its own slot.
 */
public final class AxeVolley extends PairAbility<AxeVolley.Config> {
  private static final Id KEY = Id.adapt("crafting/pair/axe_volley");
  private static final int HOTBAR = 9;

  private final Map<UUID, Volley> volleys = playerState();
  private final Subscription thrown;

  public AxeVolley(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
    thrown = Worldsplitter.onThrown(KEY, this::thrown);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().extraAxesByLevel, level), 1);
    statLore(v, Format.f(getConfig().fanDegrees) + "°", 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  public void unregister() {
    thrown.cancel();
    volleys.clear();
    super.unregister();
  }

  private void thrown(PlayerRef player, UUID axe, Vec3 direction, int sourceSlot) {
    if (getActiveLevel(player) <= 0 || marked(player, sourceSlot).isEmpty()) {
      return;
    }
    fire(player, null, player.location(), false, new Throw(direction, sourceSlot));
  }

  /** Hotbar slots other than {@code sourceSlot} holding an axe that carries the player's own crafter mark. */
  private static List<Integer> marked(PlayerRef player, int sourceSlot) {
    List<Integer> slots = new ArrayList<>();
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (slot != sourceSlot && item != null && !item.isEmpty() && ItemKinds.isAxe(item) && Forging.craftedBy(item, player)) {
        slots.add(slot);
      }
    }
    return slots;
  }

  @Override
  public Outcome run(BlockUse use) {
    Throw main = context(Throw.class);
    Worldsplitter splitter = owned(Worldsplitter.ID, Worldsplitter.class);
    if (main == null || splitter == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<Integer> slots = marked(player, main.sourceSlot());
    int count = Math.min(slots.size(), byLevel(getConfig().extraAxesByLevel, use.level()));
    volleys.put(player.uuid(), new Volley(System.currentTimeMillis() + getConfig().volleyWindowMillis,
        ConcurrentHashMap.newKeySet(), ConcurrentHashMap.newKeySet()));
    int flown = 0;
    for (int index = 0; index < count; index++) {
      int slot = slots.get(index);
      ItemRef axe = player.inventory().item(slot).copy();
      Vec3 heading = fan(main.direction(), index, getConfig().fanDegrees);
      if (splitter.throwing.throwFrom(player, slot, heading, true)) {
        launched(player, axe, heading, flown++);
      }
    }
    if (flown == 0) {
      volleys.remove(player.uuid());
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** The heading of extra axe {@code index}: alternately right and left of the aim, one fan step further each pair. */
  static Vec3 fan(Vec3 aim, int index, double stepDegrees) {
    int step = index / 2 + 1;
    double radians = Math.toRadians(stepDegrees * step * (index % 2 == 0 ? 1D : -1D));
    double cos = Math.cos(radians);
    double sin = Math.sin(radians);
    return new Vec3(aim.x() * cos - aim.z() * sin, aim.y(), aim.x() * sin + aim.z() * cos).normalize();
  }

  private void launched(PlayerRef player, ItemRef axe, Vec3 heading, int index) {
    Loc hand = player.eyeLocation().add(heading.multiply(getConfig().cueReach)).add(0D, -getConfig().cueDrop, 0D);
    FxArgs args = FxArgs.builder().vector("direction", heading).integer("index", index).id("item", axe.type()).build();
    float pitch = (float) (getConfig().whooshPitch + index * getConfig().whooshPitchStep);
    cue(hand, new FxCue(CraftingPairCues.AXE_VOLLEY, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.itemCrack(axe), 4, 0, 0, 0, 0.08D, 0.04D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, pitch));
    GuardFx.packCard(this, hand, player, PackLook.FRAGMENT, SkillMaterial.AXES_BARK, 0.2D, GuardFx.facing(heading), 4,
        (PlayerRef viewer) -> true);
  }

  /** Caps a player at one smash and one axe strike per volley; other damage passes. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef victim) || !(e.damager() instanceof PlayerRef thrower) || !AbilityDamage.dealing()) {
      return;
    }
    Volley volley = volleys.get(thrower.uuid());
    if (volley == null) {
      return;
    }
    if (volley.until() < System.currentTimeMillis()) {
      volleys.remove(thrower.uuid(), volley);
      return;
    }
    Worldsplitter splitter = owned(Worldsplitter.ID, Worldsplitter.class);
    Set<UUID> hits = splitter != null && splitter.throwing.isThrowDamage(e) ? volley.struck() : volley.smashed();
    if (!hits.add(victim.uuid())) {
      e.setCancelled(true);
    }
  }

  /** The Worldsplitter throw that set the volley off. */
  private record Throw(Vec3 direction, int sourceSlot) {
  }

  /** One volley's players already smashed and already struck by an axe, until it is over. */
  private record Volley(long until, Set<UUID> smashed, Set<UUID> struck) {
  }

  @ConfigDescription("A Worldsplitter throw takes the other axes you crafted on your hotbar with it, fanned around your aim.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra marked axes that fly with the throw at levels 1, 2 and 3.", impact = "Higher values put more smashes into each volley.")
    int[] extraAxesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Degrees between neighbouring axes of the fan.", impact = "Higher values spread the volley wider.")
    double fanDegrees = 10D;
    @ConfigDoc(value = "Milliseconds after a volley in which a player it hits takes at most one smash and one axe strike from it.", impact = "Raise it if slow returns still strike a player twice.")
    long volleyWindowMillis = 6_000L;
    @ConfigDoc(value = "Blocks ahead of the eyes where each extra axe's launch is drawn.", impact = "Higher values draw the launch farther out.")
    double cueReach = 0.6D;
    @ConfigDoc(value = "Blocks below the eyes where each extra axe's launch is drawn.", impact = "Higher values draw the launch lower.")
    double cueDrop = 0.35D;
    @ConfigDoc(value = "Pitch of the first extra axe's whoosh.", impact = "Higher values sound lighter.")
    double whooshPitch = 1.3D;
    @ConfigDoc(value = "Pitch added for each later extra axe's whoosh.", impact = "Higher values separate the whooshes more.")
    double whooshPitchStep = 0.1D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
