package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.SkillUnmutateEvent;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.BlockRestore;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.taming.TamePetRoles;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Taming leading Architect, second ability: spot guards watch a wide ground, keep Alpha's aura while their owner is
 * away and run faster; near one, an explosion leaves the owner's containers standing and the rest of what they placed
 * is rebuilt from a snapshot a few seconds later.
 */
public final class HomeGuard extends PairAbility<HomeGuard.Config> {
  private static final Id SPEED_KEY = Id.adapt("signature-home-guard-speed");
  private static final Id AIR = Id.minecraft("air");
  private static final Id WOLF_HOWL = Id.minecraft("entity.wolf.howl");
  /** The ability level a guard was last seen with, so an absent owner's guard still knows its reach. */
  private static final DataKey<Integer> GUARD_LEVEL = DataKey.adapt("taming_home_guard_level", DataCodecs.INT);

  private final MutationStore.PlayerSlot<List<String>> spots = MutationStore.player(this, "spots", DataCodecs.STRING_LIST, 1024);
  private final HomeGuardBudget budget = new HomeGuardBudget(this);
  private final HomeGuardJournal journal = new HomeGuardJournal(this, 262_144);
  private Subscription radiusHook = Subscription.NONE;
  private Subscription nearHook = Subscription.NONE;

  public HomeGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_door"));
    requires(OneMind.ID, MasterBuilder.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().spotsByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().budgetBlocks, 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    // Later chunk loads and saves maintain the journal index. Discover preloaded chunks once per activation.
    for (WorldRef world : AdaptApi.platform().host().worlds()) {
      for (ChunkPos chunk : world.loadedChunks()) {
        onChunk(world, chunk, () -> journal.owners(world, chunk));
      }
    }
    radiusHook = TamePetRoles.guardRadius((LivingRef pet) -> {
      PlayerRef owner = owner(pet);
      int level = owner == null ? 0 : guardLevel(owner, pet);
      return level > 0 ? byLevel(getConfig().radiusByLevel, level) : 0D;
    });
    nearHook = Alpha.nearOverride((PlayerRef owner, LivingRef pet) -> guardLevel(owner, pet) > 0);
  }

  @Override
  public void unregister() {
    radiusHook.cancel();
    nearHook.cancel();
    journal.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> enlist(player));
      }
    }
  }

  /** Registers the owner's spot guards in reach up to the level's spot cap, and stamps and speeds them up. */
  void enlist(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !requirementsMet(player)) {
      return;
    }
    double scan = getConfig().scanRadius;
    Map<LivingRef, String> guards = new LinkedHashMap<>();
    for (LivingRef pet : TamePets.near(player, scan)) {
      Loc spot = TamePetRoles.role(pet) == TamePetRoles.Role.GUARD_SPOT ? TamePetRoles.spot(pet) : null;
      if (spot != null) {
        guards.put(pet, HomeGuardPieces.spotKey(spot));
      } else if (pet.data().has(GUARD_LEVEL)) {
        AdaptApi.scheduler().runEntity(pet, () -> stand(pet, 0));
      }
    }
    List<String> registered = new ArrayList<>(spots.getOr(player, List::of));
    if (guards.isEmpty() && registered.isEmpty()) {
      return;
    }
    Loc at = player.location();
    boolean changed = registered.removeIf((String key) -> !guards.containsValue(key) && abandoned(at, key, scan));
    int cap = byLevel(getConfig().spotsByLevel, level);
    for (Map.Entry<LivingRef, String> entry : guards.entrySet()) {
      LivingRef guard = entry.getKey();
      String key = entry.getValue();
      boolean held = registered.contains(key);
      if (!held && registered.size() < cap) {
        registered.add(key);
        changed = true;
        held = true;
      }
      int stamp = held ? level : 0;
      AdaptApi.scheduler().runEntity(guard, () -> stand(guard, stamp));
    }
    if (changed) {
      spots.set(player, registered.isEmpty() ? null : registered);
    }
  }

  /** A registered spot in reach that no guard keeps any more. */
  private static boolean abandoned(Loc at, String key, double scan) {
    Loc spot = HomeGuardPieces.parseSpot(key);
    return spot == null || (spot.sameWorld(at) && spot.distanceSquared(at) <= scan * scan);
  }

  /** Stamps {@code guard} with {@code level} and its speed share, or takes both off at 0. */
  private void stand(LivingRef guard, int level) {
    if (!guard.isValid()) {
      return;
    }
    if (level <= 0) {
      guard.data().remove(GUARD_LEVEL);
      guard.removeModifier(Attributes.MOVEMENT_SPEED, SPEED_KEY);
      return;
    }
    if (stamp(guard) != level) {
      guard.data().set(GUARD_LEVEL, level);
    }
    if (guard.hasAttribute(Attributes.MOVEMENT_SPEED)) {
      AttributeMod speed = new AttributeMod(SPEED_KEY, getConfig().speedShare, AttributeOperation.ADD_MULTIPLIED_BASE);
      if (!speed.equals(guard.modifier(Attributes.MOVEMENT_SPEED, SPEED_KEY))) {
        guard.setModifier(Attributes.MOVEMENT_SPEED, speed);
      }
    }
  }

  /** The level {@code pet} guards a spot with for {@code owner}: their active level, 0 when it is not their stamped guard. */
  private int guardLevel(PlayerRef owner, LivingRef pet) {
    Integer stamp = pet.data().get(GUARD_LEVEL);
    if (stamp == null || stamp <= 0 || !owner.uuid().equals(pet.tameOwner())
        || TamePetRoles.role(pet) != TamePetRoles.Role.GUARD_SPOT) {
      return 0;
    }
    return owner.isOnline() ? getActiveLevel(owner) : stamp;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(SkillUnmutateEvent e) {
    if (e.pair().equals(getSlot().pair())) {
      for (LivingRef pet : TamePets.near(e.player(), getConfig().scanRadius)) {
        AdaptApi.scheduler().runEntity(pet, () -> stand(pet, 0));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityExplodeEvent e) {
    if (!e.isCancelled()) {
      blast(e.location(), e.blocks());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockExplodeEvent e) {
    if (!e.isCancelled()) {
      blast(e.block().location().add(0.5D, 0.5D, 0.5D), e.blocks());
    }
  }

  /** Spares and saves the blocks of every owner with a live guard in reach of {@code at}, out of the blast list. */
  void blast(Loc at, List<BlockRef> blocks) {
    if (blocks.isEmpty()) {
      return;
    }
    Map<UUID, Guard> guards = null;
    Map<UUID, List<BlockRef>> owned = new HashMap<>();
    List<BlockRef> spared = new ArrayList<>();
    for (BlockRef block : blocks) {
      OwnedPlacements.Mark mark = OwnedPlacements.at(block);
      if (mark == null) {
        continue;
      }
      // A blast through natural terrain needs no search for guards, even for an offline owner.
      if (guards == null) {
        guards = guards(at);
        if (guards.isEmpty()) {
          return;
        }
      }
      Guard guard = guards.get(mark.owner());
      if (guard == null) {
        continue;
      }
      if (HomeGuardPieces.keepsWhole(block)) {
        spared.add(block);
        guard.used = true;
        BlockRef partner = HomeGuardPieces.partner(block);
        if (partner != null) {
          spared.add(partner);
        }
      } else {
        owned.computeIfAbsent(mark.owner(), (UUID id) -> new ArrayList<>()).add(block);
      }
    }
    if (guards == null) {
      return;
    }
    HomeGuardPieces.removeAll(blocks, spared);
    for (Map.Entry<UUID, List<BlockRef>> entry : owned.entrySet()) {
      Guard guard = guards.get(entry.getKey());
      Blast blast = new Blast(guard, entry.getValue(), blocks);
      if (guard.owner != null) {
        fire(guard.owner, guard.pet, at, false, blast);
      } else {
        List<BlockRestore.Saved> saved = take(guard, entry.getValue(), blocks);
        if (!saved.isEmpty()) {
          journal.save(guard.ownerId, AdaptApi.clock().millis(), getConfig().budgetWindowMillis, saved);
        }
      }
    }
    for (Guard guard : guards.values()) {
      if (guard.used) {
        howl(guard);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Blast blast = context(Blast.class);
    if (blast == null) {
      return Outcome.MISSED;
    }
    List<BlockRestore.Saved> saved = take(blast.guard(), blast.owned(), blast.blocks());
    if (saved.isEmpty()) {
      return Outcome.MISSED;
    }
    rebuild(use.player(), saved);
    return Outcome.QUIET;
  }

  /** The nearest live, stamped spot guard of each owner whose watch reaches {@code at}. */
  private Map<UUID, Guard> guards(Loc at) {
    double reach = 0D;
    for (int radius : getConfig().radiusByLevel) {
      reach = Math.max(reach, radius);
    }
    Map<UUID, Guard> found = new HashMap<>();
    for (EntityRef entity : at.world().entitiesIn(Box.around(at.position(), reach, reach, reach),
        (EntityRef candidate) -> candidate instanceof LivingRef && candidate.data().has(GUARD_LEVEL))) {
      LivingRef pet = (LivingRef) entity;
      UUID ownerId = pet.tameOwner();
      Loc spot = TamePetRoles.spot(pet);
      if (ownerId == null || spot == null || pet.isDead() || !pet.isValid() || !spot.sameWorld(at)) {
        continue;
      }
      PlayerRef owner = AdaptApi.platform().host().player(ownerId);
      int level = owner == null ? stamp(pet) : guardLevel(owner, pet);
      if (owner != null && owner.isOnline() && !requirementsMet(owner)) {
        level = 0;
      }
      double radius = level <= 0 ? -1D : byLevel(getConfig().radiusByLevel, level);
      double distance = spot.add(0.5D, 0D, 0.5D).distanceSquared(at);
      Guard best = found.get(ownerId);
      if (radius >= 0D && distance <= radius * radius && (best == null || distance < best.distance)) {
        found.put(ownerId, new Guard(pet, ownerId, owner != null && owner.isOnline() ? owner : null, spot, distance));
      }
    }
    return found;
  }

  private static int stamp(LivingRef pet) {
    Integer stamp = pet.data().get(GUARD_LEVEL);
    return stamp == null ? 0 : stamp;
  }

  /**
   * Snapshots as many of {@code owned} as the spot's budget allows, with the other half of a two-block piece, takes
   * them out of the blast list and clears them with no drops.
   */
  private List<BlockRestore.Saved> take(Guard guard, List<BlockRef> owned, List<BlockRef> blocks) {
    List<BlockRef> pieces = new ArrayList<>();
    Set<BlockRef> seen = new HashSet<>();
    for (BlockRef block : owned) {
      if (guard.owner != null && !mayBuild(guard.owner, block)) {
        continue;
      }
      if (seen.add(block)) {
        pieces.add(block);
      }
      BlockRef partner = HomeGuardPieces.partner(block);
      if (partner != null && seen.add(partner)) {
        pieces.add(partner);
      }
    }
    int allowed = budget.spend(guard.spot, pieces.size(), getConfig().budgetBlocks, getConfig().budgetWindowMillis);
    if (allowed <= 0) {
      return List.of();
    }
    pieces.sort(Comparator.comparingInt(BlockRef::y));
    List<BlockRestore.Saved> saved = new ArrayList<>();
    for (BlockRef block : pieces.subList(0, allowed)) {
      saved.add(new BlockRestore.Saved(block, block.state()));
    }
    List<BlockRef> taken = new ArrayList<>();
    for (BlockRestore.Saved entry : saved) {
      taken.add(entry.block());
    }
    HomeGuardPieces.removeAll(blocks, taken);
    for (int index = saved.size() - 1; index >= 0; index--) {
      saved.get(index).block().setType(AIR, false);
    }
    guard.used = true;
    return saved;
  }

  /** Puts the blocks back one layer at a time, lowest first, and marks them as the owner's again. */
  private void rebuild(PlayerRef owner, List<BlockRestore.Saved> saved) {
    List<BlockRestore.Saved> sorted = new ArrayList<>(saved);
    sorted.sort(Comparator.comparingInt((BlockRestore.Saved entry) -> entry.block().y()));
    int pace = Math.max(1, getConfig().rebuildPerTick);
    int delay = getConfig().rebuildDelayTicks;
    int index = 0;
    while (index < sorted.size()) {
      int y = sorted.get(index).block().y();
      List<BlockRestore.Saved> layer = new ArrayList<>();
      while (index < sorted.size() && sorted.get(index).block().y() == y) {
        layer.add(sorted.get(index++));
      }
      BlockRestore.schedule(owner, layer, delay, pace);
      int settled = delay + ((layer.size() - 1) / pace) + 1;
      Loc middle = HomeGuardPieces.middle(layer);
      AdaptApi.scheduler().runAt(middle, () -> risen(owner, layer, middle), settled);
      delay = settled + getConfig().layerGapTicks;
    }
  }

  private void risen(PlayerRef owner, List<BlockRestore.Saved> layer, Loc middle) {
    int count = 0;
    for (BlockRestore.Saved entry : layer) {
      if (entry.block().type().equals(entry.state().type())) {
        XpProvenance.recordPlacement(entry.block(), owner);
        count++;
      }
    }
    if (count == 0) {
      return;
    }
    int rebuilt = count;
    cue(middle, new FxCue(TamingDeclarations.CUE_HOME_GUARD, FxArgs.builder().text("kind", "rise")
            .integer("count", rebuilt).id("block", layer.getFirst().state().type()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback.particle(Particles.WAX_ON, Math.min(6, rebuilt), 0D, 0.5D, 0D, 0.6D, 0D)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.6F, 1F));
  }

  private void howl(Guard guard) {
    LivingRef pet = guard.pet;
    Id call = WOLF_HOWL;
    if (!Id.minecraft("wolf").equals(pet.type())) {
      call = SpeciesSounds.of(pet.type(), SpeciesSounds.Voice.ANGRY).orElse(Sounds.ENTITY_WOLF_HURT);
    }
    Id sound = call;
    cue(pet, new FxCue(TamingDeclarations.CUE_HOME_GUARD, FxArgs.builder().text("kind", "howl").id("species", pet.type())
            .number("height", pet.height()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, guard.owner,
        (FxEmitter fallback) -> fallback.sound(sound, 0.8F, 1F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    PlayerRef player = e.player();
    AdaptApi.scheduler().runEntity(player, () -> {
      for (WorldRef world : AdaptApi.platform().host().worlds()) {
        for (ChunkPos chunk : journal.chunks(world)) {
          onChunk(world, chunk, () -> returned(player, world, chunk));
        }
      }
    }, getConfig().rebuildDelayTicks);
  }

  private void onChunk(WorldRef world, ChunkPos chunk, Runnable action) {
    if (AdaptApi.scheduler().owns(world, chunk.x(), chunk.z())) {
      action.run();
    } else {
      AdaptApi.scheduler().runAt(new Loc(world, chunk.x() << 4, 0D, chunk.z() << 4), () -> {
        if (isRuntimeRegistered()) {
          action.run();
        }
      });
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    if (e.phase() != ChunkEvent.Phase.LOAD) {
      return;
    }
    for (UUID ownerId : journal.owners(e.world(), e.chunk())) {
      PlayerRef owner = AdaptApi.platform().host().player(ownerId);
      if (owner != null && owner.isOnline()) {
        returned(owner, e.world(), e.chunk());
      }
    }
  }

  /** The owner is back: their journaled blocks in the chunk are rebuilt where they may still build. */
  private void returned(PlayerRef owner, WorldRef world, ChunkPos chunk) {
    if (!owner.isOnline()) {
      return;
    }
    List<BlockRestore.Saved> saved = journal.take(world, chunk, owner.uuid(), AdaptApi.clock().millis(),
        getConfig().budgetWindowMillis);
    List<BlockRestore.Saved> allowed = new ArrayList<>();
    for (BlockRestore.Saved entry : saved) {
      if (mayBuild(owner, entry.block())) {
        allowed.add(entry);
      }
    }
    if (!allowed.isEmpty()) {
      rebuild(owner, allowed);
    }
  }

  /** Protections and the place probe both let {@code owner} build at {@code block}, so a taken block can come back. */
  private boolean mayBuild(PlayerRef owner, BlockRef block) {
    return canBlockPlace(owner, block.location()) && ProtectionProbes.attemptBlockPlaceProbe(owner, block);
  }

  private @Nullable PlayerRef owner(LivingRef pet) {
    UUID ownerId = pet.tameOwner();
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    return owner != null && owner.isOnline() ? owner : null;
  }

  /** One owner's blocks in one blast, with the guard that answers it and the blast list to take them from. */
  private record Blast(Guard guard, List<BlockRef> owned, List<BlockRef> blocks) {
  }

  /** A guard answering one blast: its pet, its owner (null while away), its spot and how far the blast was. */
  private static final class Guard {
    private final LivingRef pet;
    private final UUID ownerId;
    private final @Nullable PlayerRef owner;
    private final Loc spot;
    private final double distance;
    private boolean used;

    private Guard(LivingRef pet, UUID ownerId, @Nullable PlayerRef owner, Loc spot, double distance) {
      this.pet = pet;
      this.ownerId = ownerId;
      this.owner = owner;
      this.spot = spot;
      this.distance = distance;
    }
  }

  @ConfigDescription("Guard pets watch wider ground and keep your aura while you are away; near one, explosions spare your containers and your other blocks are rebuilt.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius a spot guard watches and protects around its spot, in blocks, at levels 1, 2 and 3.", impact = "Higher values cover more of your build.")
    int[] radiusByLevel = {24, 32, 48};
    @ConfigDoc(value = "Guard spots that get this ability, at levels 1, 2 and 3.", impact = "Higher values protect more places at once.")
    int[] spotsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Ticks between a blast and the first rebuilt layer.", impact = "Lower values rebuild sooner.")
    int rebuildDelayTicks = 60;
    @ConfigDoc(value = "Ticks between two rebuilt layers.", impact = "Higher values rebuild more slowly and visibly.")
    int layerGapTicks = 2;
    @ConfigDoc(value = "Most blocks rebuilt in one tick.", impact = "Higher values rebuild big holes faster at some cost.")
    int rebuildPerTick = 64;
    @ConfigDoc(value = "Blocks one guard spot may rebuild in each budget window.", impact = "Higher values rebuild more of a long bombardment.")
    int budgetBlocks = 256;
    @ConfigDoc(value = "Length of the rebuild budget window, and how long blocks taken while you are away wait for you, in milliseconds.", impact = "Higher values refill the budget more slowly and keep blocks longer.")
    long budgetWindowMillis = 600_000L;
    @ConfigDoc(value = "Share of base movement speed a guard gains.", impact = "Higher values let guards reach threats sooner.")
    double speedShare = 0.3D;
    @ConfigDoc(value = "Radius around you in which guard pets are enlisted each second, in blocks.", impact = "Higher values pick up guards farther away.")
    double scanRadius = 96D;
  }
}
