package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryMoveItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Brewing leading Architect, third ability: a brewing stand you own, set on a stepped frame of full blocks, becomes a
 * spire while finished potions fill its bottle slots and its ingredient slot is empty. Each pulse it gives the lasting
 * effects of its bottles to you, your allies and your pets in reach, and its harmful ones to monsters instead. Each
 * bottle feeds it for a while, then leaves an empty glass bottle.
 */
public final class TonicSpire extends PairAbility<TonicSpire.Config> {
  private static final Id BREWING_STAND = Id.minecraft("brewing_stand");
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final Id AMBIENT = Id.minecraft("block.beacon.ambient");
  private static final Id EMPTIED = Id.minecraft("block.brewing_stand.brew");
  private static final int MAX_TIER = 3;
  static final DataKey<Integer> FEED = DataKey.adapt("tonic_spire_feed", DataCodecs.INT);
  private final Map<BlockRef, Frame> stands = new ConcurrentHashMap<>();
  private final Map<UUID, AtomicInteger> running = new ConcurrentHashMap<>();

  public TonicSpire(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("beacon"));
    setInterval(getConfig().pulseTicks * 50L);
  }

  @Override
  protected void onRuntimeActivated() {
    super.onRuntimeActivated();
    for (WorldRef world : AdaptApi.platform().host().worlds()) {
      for (ChunkPos chunk : world.loadedChunks()) {
        AdaptApi.scheduler().runAt(new Loc(world, chunk.x() << 4, 0D, chunk.z() << 4), () -> scan(world, chunk));
      }
    }
  }

  @Override
  public void unregister() {
    stands.clear();
    running.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByTier, byLevel(getConfig().maxTierByLevel, level))), 1);
    statLore(v, Format.f(byLevel(getConfig().feedMinutesByLevel, level)), 2);
  }

  @Override
  public boolean hasTickDemand() {
    return !stands.isEmpty();
  }

  @Override
  public void onTick() {
    running.clear();
    for (BlockRef block : stands.keySet()) {
      AdaptApi.scheduler().runAt(block.location(), () -> pulse(block));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (BREWING_STAND.equals(e.block().type()) && getActiveLevel(e.player()) > 0) {
      stands.put(e.block(), Frame.UNCHECKED);
    } else {
      touched(e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (stands.remove(e.block()) == null) {
      touched(e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryOpenEvent e) {
    if (e.kind() == InventoryKind.BREWING && e.holderBlock() != null) {
      track(e.holderBlock());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryMoveItemEvent e) {
    if (!e.isCancelled() && e.destinationKind() == InventoryKind.BREWING && e.destinationBlock() != null) {
      track(e.destinationBlock());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    if (e.phase() == ChunkEvent.Phase.LOAD) {
      scan(e.world(), e.chunk());
    } else {
      stands.keySet().removeIf((BlockRef block) -> block.world().uid().equals(e.world().uid())
          && block.x() >> 4 == e.chunk().x() && block.z() >> 4 == e.chunk().z());
    }
  }

  private void scan(WorldRef world, ChunkPos chunk) {
    for (BlockRef block : world.blockEntities(chunk.x(), chunk.z())) {
      if (BREWING_STAND.equals(block.type())) {
        track(block);
      }
    }
  }

  private void track(BlockRef block) {
    if (BREWING_STAND.equals(block.type()) && BlockOwners.owner(block).isPresent()) {
      stands.putIfAbsent(block, Frame.UNCHECKED);
    }
  }

  /** A block placed or broken where it could be part of a spire's frame makes that spire check its frame again. */
  private void touched(BlockRef block) {
    for (Map.Entry<BlockRef, Frame> entry : stands.entrySet()) {
      BlockRef stand = entry.getKey();
      int below = stand.y() - block.y();
      if (below >= 1 && below <= MAX_TIER && Math.abs(stand.x() - block.x()) <= below
          && Math.abs(stand.z() - block.z()) <= below && stand.world().uid().equals(block.world().uid())) {
        stands.replace(stand, entry.getValue(), Frame.UNCHECKED);
      }
    }
  }

  private void pulse(BlockRef block) {
    Optional<BrewingStandRef> found = block.brewingStand();
    UUID owner = found.isEmpty() ? null : BlockOwners.owner(block).orElse(null);
    if (owner == null) {
      stands.remove(block);
      return;
    }
    PlayerRef player = AdaptApi.platform().host().player(owner);
    if (player == null || !player.isOnline() || getActiveLevel(player) <= 0 || !found.get().ingredient().isEmpty()) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Frame frame = stands.getOrDefault(block, Frame.UNCHECKED);
    if (now - frame.checkedAt() >= getConfig().frameCheckMillis) {
      frame = new Frame(tier(block), now);
      stands.put(block, frame);
    }
    if (frame.tier() > 0) {
      fire(player, null, block.center(), false, new Pulse(found.get(), frame.tier()));
    }
  }

  /** How many stepped layers of full blocks stand under the stand: 3x3, then 5x5, then 7x7. */
  static int tier(BlockRef stand) {
    int tier = 0;
    for (int layer = 1; layer <= MAX_TIER; layer++) {
      for (int dx = -layer; dx <= layer; dx++) {
        for (int dz = -layer; dz <= layer; dz++) {
          BlockRef block = stand.relative(dx, -layer, dz);
          if (!block.isSolid() || block.isLiquid()) {
            return tier;
          }
        }
      }
      tier = layer;
    }
    return tier;
  }

  @Override
  public Outcome run(BlockUse use) {
    Pulse pulse = context(Pulse.class);
    PlayerRef owner = use.player();
    if (pulse == null || running.computeIfAbsent(owner.uuid(), (UUID ignored) -> new AtomicInteger())
        .incrementAndGet() > byLevel(getConfig().spiresByLevel, use.level())) {
      return Outcome.MISSED;
    }
    BrewingStandRef stand = pulse.stand();
    Map<Id, EffectInstance> helpful = new LinkedHashMap<>();
    Map<Id, EffectInstance> harmful = new LinkedHashMap<>();
    int emptied = 0;
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
      ItemRef bottle = stand.bottle(slot);
      List<EffectInstance> effects = bottle == null || bottle.isEmpty() ? List.of() : Brews.effects(bottle);
      boolean feeds = false;
      for (EffectInstance effect : effects) {
        if (Brews.instant(effect.type())) {
          continue;
        }
        feeds = true;
        Map<Id, EffectInstance> side = Brews.harmful(effect.type()) ? harmful : helpful;
        EffectInstance held = side.get(effect.type());
        if (held == null || held.amplifier() < effect.amplifier()) {
          side.put(effect.type(), EffectInstance.of(effect.type(), getConfig().effectTicks, effect.amplifier()));
        }
      }
      if (feeds && feed(stand, slot, bottle, use.level())) {
        emptied++;
      }
    }
    if (helpful.isEmpty() && harmful.isEmpty()) {
      return Outcome.MISSED;
    }
    BlockRef block = stand.block();
    Loc center = block.center();
    double radius = byLevel(getConfig().radiusByTier, Math.min(pulse.tier(), byLevel(getConfig().maxTierByLevel, use.level())));
    List<EffectInstance> buffs = new ArrayList<>(helpful.values());
    List<EffectInstance> banes = new ArrayList<>(harmful.values());
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (!(entity instanceof LivingRef living) || !living.isValid() || living.location().distance(center) > radius) {
        continue;
      }
      if (!buffs.isEmpty() && TargetRules.isAlly(owner, living)) {
        for (EffectInstance buff : buffs) {
          Brews.give(living, buff);
        }
      } else if (!banes.isEmpty() && !(living instanceof PlayerRef) && living.has(EntityTrait.MONSTER)
          && !TargetRules.isAlly(owner, living)) {
        Brews.dose(this, owner, living, banes);
      }
    }
    List<EffectInstance> all = new ArrayList<>(buffs);
    all.addAll(banes);
    Rgb color = BrewFx.color(all);
    int dry = emptied;
    cue(center, new FxCue(BrewingDeclarations.Cues.TONIC_SPIRE, FxArgs.builder().color("color", color)
            .integer("tier", pulse.tier()).integer("emptied", dry).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> {
          fallback.column(BrewFx.swirl(color), getConfig().fallbackParticles, getConfig().columnHeight)
              .sound(AMBIENT, 0.3F, 1.0F);
          if (dry > 0) {
            fallback.sound(EMPTIED, 0.6F, 1.2F);
          }
        });
    return Outcome.QUIET;
  }

  /** Spends one pulse of the bottle's feed time; true when it ran out and the bottle was left empty. */
  private boolean feed(BrewingStandRef stand, int slot, ItemRef bottle, int level) {
    int full = (int) Math.round(byLevel(getConfig().feedMinutesByLevel, level) * 1200D);
    int left = bottle.data().getOrDefault(FEED, full) - getConfig().pulseTicks;
    if (left <= 0) {
      stand.setBottle(slot, AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1));
      return true;
    }
    bottle.data().set(FEED, left);
    stand.setBottle(slot, bottle);
    return false;
  }

  /** Feed ticks left in the bottle at {@code slot}, or null when it has not fed a spire yet. */
  static @Nullable Integer feedLeft(BrewingStandRef stand, int slot) {
    ItemRef bottle = stand.bottle(slot);
    return bottle == null || bottle.isEmpty() ? null : bottle.data().get(FEED);
  }

  private record Frame(int tier, long checkedAt) {
    static final Frame UNCHECKED = new Frame(0, Long.MIN_VALUE / 2L);
  }

  private record Pulse(BrewingStandRef stand, int tier) {
  }

  @ConfigDescription("A brewing stand you own on a stepped frame of full blocks gives its potions to you, your allies and your pets nearby.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of a spire on a frame of one, two and three tiers, in blocks.", impact = "Higher values cover a wider base.")
    double[] radiusByTier = {12D, 20D, 28D};
    @ConfigDoc(value = "Highest frame tier a spire can use at levels 1, 2 and 3.", impact = "Higher values let lower levels use the wider frames.")
    int[] maxTierByLevel = {1, 2, 3};
    @ConfigDoc(value = "Minutes one bottle feeds a spire at levels 1, 2 and 3.", impact = "Higher values make each load last longer.")
    double[] feedMinutesByLevel = {10D, 15D, 20D};
    @ConfigDoc(value = "Spires one player can run at once at levels 1, 2 and 3.", impact = "Higher values cover more of a base.")
    int[] spiresByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks between pulses; read when the ability loads.", impact = "Lower values refresh effects sooner but cost more.")
    int pulseTicks = 80;
    @ConfigDoc(value = "Length of each effect a pulse gives, in ticks; keep it above the pulse so effects do not blink off.", impact = "Higher values let effects linger after you leave the reach.")
    int effectTicks = 120;
    @ConfigDoc(value = "How long a spire trusts its last frame check before checking again, in milliseconds.", impact = "Lower values notice frame changes no event reported sooner.")
    long frameCheckMillis = 60_000L;
    @ConfigDoc(value = "Particles in the column a plain client sees each pulse.", impact = "Higher values show a thicker column without the Adapt client.")
    int fallbackParticles = 8;
    @ConfigDoc(value = "Height of the plain column above the stand, in blocks.", impact = "Higher values show a taller column.")
    double columnHeight = 2.5D;
  }
}
