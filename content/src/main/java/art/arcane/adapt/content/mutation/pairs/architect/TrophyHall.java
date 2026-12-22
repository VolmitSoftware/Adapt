package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.Enclosures;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.HangingBreakByEntityEvent;
import art.arcane.adapt.platform.event.entity.HangingPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Hunter, second ability: an item frame you placed in a room you built, holding a mob's head or its
 * signature drop, is a trophy of that species. For each species mounted you hit it harder and it hits you less,
 * wherever you are; a head counts double. Frames hold what they were given: the platform cannot read a frame's item,
 * so a mount is the click that put the item in, read as the stack that left your hand.
 */
public final class TrophyHall extends PairAbility<TrophyHall.Config> {
  private static final DataKey<String> OWNER_KEY = DataKey.adapt("trophy-frame-owner", DataCodecs.STRING);
  private static final DataKey<String> FILLED_KEY = DataKey.adapt("trophy-frame-filled", DataCodecs.STRING);
  private static final String SEPARATOR = "|";
  private final MutationStore.PlayerSlot<List<String>> mounted = MutationStore.player(this, "mounted", DataCodecs.STRING_LIST, 4096);
  private final Map<UUID, List<Trophy>> cache = playerState();

  /** One mounted trophy: its frame and where it hangs, the species it names and whether it is a head. */
  record Trophy(UUID frame, UUID world, int x, int y, int z, Id species, boolean head) {
    String encode() {
      return frame + SEPARATOR + world + SEPARATOR + x + SEPARATOR + y + SEPARATOR + z + SEPARATOR + species + SEPARATOR + head;
    }

    static @Nullable Trophy decode(String line) {
      String[] part = line.split("\\|");
      try {
        Id species = Id.tryParse(part[5]);
        return part.length == 7 && species != null
            ? new Trophy(UUID.fromString(part[0]), UUID.fromString(part[1]), Integer.parseInt(part[2]),
            Integer.parseInt(part[3]), Integer.parseInt(part[4]), species, Boolean.parseBoolean(part[6])) : null;
      } catch (RuntimeException malformed) {
        return null;
      }
    }
  }

  private record Mount(EntityRef frame, Id species, boolean head) {
  }

  public TrophyHall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("item_frame"));
    setInterval(2_000);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().speciesByLevel, level), 2);
    statLore(v, "x" + Format.f(getConfig().headMultiplier, 0), 3);
  }

  /** Where the platform reports who placed a frame, that player owns it. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(HangingPlaceEvent e) {
    if (e.player() != null && !e.isCancelled() && e.entity().has(EntityTrait.ITEM_FRAME)) {
      e.entity().data().set(OWNER_KEY, e.player().uuid().toString());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    EntityRef frame = e.clicked();
    if (e.isCancelled() || !frame.has(EntityTrait.ITEM_FRAME) || getActiveLevel(player) <= 0 || frame.data().has(FILLED_KEY)) {
      return;
    }
    String owner = frame.data().get(OWNER_KEY);
    if (owner != null && !owner.equals(player.uuid().toString())) {
      return;
    }
    ItemRef held = player.inventory().hand(e.hand() == null ? Hand.MAIN_HAND : e.hand());
    TrophySpecies.Kind kind = held == null || held.isEmpty() ? null : TrophySpecies.of(held.type());
    if (kind == null || (owner == null && !canBlockPlace(player, frame.location()))) {
      return;
    }
    Id item = held.type();
    int before = held.amount();
    Hand hand = e.hand() == null ? Hand.MAIN_HAND : e.hand();
    AdaptApi.scheduler().runEntity(player, () -> {
      ItemRef now = player.inventory().hand(hand);
      boolean spent = !player.gameMode().isSurvivalLike() || now == null || now.isEmpty() || now.amount() < before;
      if (spent && frame.isValid() && !frame.data().has(FILLED_KEY)) {
        frame.data().set(OWNER_KEY, player.uuid().toString());
        frame.data().set(FILLED_KEY, item.toString());
        room(player, new Mount(frame, kind.species(), kind.head()));
      }
    }, 1L);
  }

  private void room(PlayerRef player, Mount mount) {
    BlockRef seed = mount.frame().location().world().blockAt(mount.frame().location().blockX(),
        mount.frame().location().blockY(), mount.frame().location().blockZ());
    Enclosures.Rules rules = new Enclosures.Rules(getConfig().roomMaxCells, getConfig().cellsPerTick, true);
    Enclosures.find(player, seed, rules).thenAccept((@Nullable Enclosures.Room room) -> {
      if (room != null && !room.shell().isEmpty()
          && room.shellByOwner().getOrDefault(player.uuid(), 0) >= room.shell().size() * getConfig().ownedShellShare) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, mount.frame().location(), false, mount));
      }
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    Mount mount = context(Mount.class);
    PlayerRef player = use.player();
    if (mount == null || !mount.frame().isValid()) {
      return Outcome.MISSED;
    }
    Loc at = mount.frame().location();
    List<Trophy> all = new ArrayList<>(trophies(player));
    all.removeIf((Trophy old) -> old.frame().equals(mount.frame().uuid()));
    all.add(new Trophy(mount.frame().uuid(), at.world().uid(), at.blockX(), at.blockY(), at.blockZ(), mount.species(), mount.head()));
    save(player, all);
    addStat(player, "architect.trophy-hall.mounted", 1);
    cue(at, new FxCue(ArchitectDeclarations.Cues.TROPHY_HALL,
            FxArgs.builder().flag("head", mount.head()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.END_ROD, 6, 0.3D).sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.4F));
    return Outcome.QUIET;
  }

  /** The player's mounted trophies, in mount order. */
  private List<Trophy> trophies(PlayerRef player) {
    return cache.computeIfAbsent(player.uuid(), (UUID id) -> {
      List<String> lines = mounted.get(player);
      List<Trophy> read = new ArrayList<>();
      if (lines != null) {
        for (String line : lines) {
          Trophy trophy = Trophy.decode(line);
          if (trophy != null) {
            read.add(trophy);
          }
        }
      }
      return read;
    });
  }

  private void save(PlayerRef player, List<Trophy> all) {
    List<String> lines = new ArrayList<>(all.size());
    for (Trophy trophy : all) {
      lines.add(trophy.encode());
    }
    mounted.set(player, lines);
    cache.put(player.uuid(), List.copyOf(all));
  }

  /** The bonus per species at {@code level}: the first species up to the cap, a head doubling a drop. */
  private Map<Id, Double> bonuses(PlayerRef player, int level) {
    int cap = byLevel(getConfig().speciesByLevel, level);
    double base = byLevel(getConfig().bonusByLevel, level);
    Map<Id, Double> found = new LinkedHashMap<>();
    for (Trophy trophy : trophies(player)) {
      double value = trophy.head() ? base * getConfig().headMultiplier : base;
      if (found.containsKey(trophy.species())) {
        found.merge(trophy.species(), value, Math::max);
      } else if (found.size() < cap) {
        found.put(trophy.species(), value);
      }
    }
    return found;
  }

  private double bonus(PlayerRef player, LivingRef mob) {
    int level = getActiveLevel(player);
    if (level <= 0 || mob instanceof PlayerRef || TargetRules.isBoss(mob) || trophies(player).isEmpty()) {
      return 0D;
    }
    return bonuses(player, level).getOrDefault(TrophySpecies.speciesOf(mob.type()), 0D);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    EntityRef source = e.damager() instanceof ProjectileRef shot && shot.shooter() != null ? shot.shooter() : e.damager();
    if (source instanceof PlayerRef player && e.entity() instanceof LivingRef victim) {
      double up = bonus(player, victim);
      if (up > 0D) {
        e.setDamage(e.damage() * (1D + up));
        addStat(player, "architect.trophy-hall.strikes", 1);
        cue(victim.location().add(0D, victim.height() * 0.6D, 0D), new FxCue(ArchitectDeclarations.Cues.TROPHY_HALL,
                FxArgs.builder().flag("strike", true).build()),
            FxPriority.COMBAT, FxKind.AESTHETIC, player,
            (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 3, 0.2D));
      }
    } else if (e.entity() instanceof PlayerRef victim && source instanceof LivingRef attacker) {
      double down = bonus(victim, attacker);
      if (down > 0D) {
        e.setDamage(e.damage() * (1D - Math.min(down, getConfig().maxReduction)));
      }
    }
  }

  /** A frame knocked down loses its trophy at once. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(HangingBreakByEntityEvent e) {
    if (!e.isCancelled()) {
      drop(e.entity().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onFrameHit(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.entity().has(EntityTrait.ITEM_FRAME)) {
      drop(e.entity().uuid());
    }
  }

  private void drop(UUID frame) {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && trophies(player).stream().anyMatch((Trophy t) -> t.frame().equals(frame))) {
        List<Trophy> kept = new ArrayList<>(trophies(player));
        kept.removeIf((Trophy t) -> t.frame().equals(frame));
        save(player, kept);
      }
    }
  }

  /** Rechecks each trophy whose chunk is loaded: a frame that is gone takes its trophy with it. */
  @Override
  public void onTick() {
    if (cache.isEmpty()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player == null || !cache.containsKey(player.uuid())) {
        continue;
      }
      for (Trophy trophy : List.copyOf(trophies(player))) {
        WorldRef world = AdaptApi.platform().host().world(trophy.world());
        if (world != null && world.isChunkLoaded(trophy.x() >> 4, trophy.z() >> 4)) {
          AdaptApi.scheduler().runAt(new Loc(world, trophy.x() + 0.5D, trophy.y(), trophy.z() + 0.5D), () -> verify(player, trophy, world));
        }
      }
    }
  }

  private void verify(PlayerRef player, Trophy trophy, WorldRef world) {
    Box around = Box.around(new art.arcane.adapt.platform.value.Vec3(trophy.x() + 0.5D, trophy.y() + 0.5D, trophy.z() + 0.5D), 1.5D, 1.5D, 1.5D);
    boolean here = !world.entitiesIn(around, (EntityRef found) -> found.uuid().equals(trophy.frame()) && found.has(EntityTrait.ITEM_FRAME)).isEmpty();
    if (!here) {
      drop(trophy.frame());
    }
  }

  @ConfigDescription("Framing a mob's head or drop in a room you built makes you hit that species harder and take less from it, everywhere.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage you deal each mounted species, and damage it deals you less, at levels 1, 2 and 3.", impact = "Higher values make trophy species weaker against you.")
    double[] bonusByLevel = {0.1D, 0.15D, 0.2D};
    @ConfigDoc(value = "Most species that count at levels 1, 2 and 3.", impact = "Higher values cover more of the mobs you hunt.")
    int[] speciesByLevel = {6, 10, 16};
    @ConfigDoc(value = "Multiplier on the bonus when the trophy is the mob's head.", impact = "Higher values reward heads over drops.")
    double headMultiplier = 2D;
    @ConfigDoc(value = "Most share of an incoming hit a trophy species may cut.", impact = "Lower values keep trophy species dangerous.")
    double maxReduction = 0.6D;
    @ConfigDoc(value = "Share of the room's walls, floor and roof that must be blocks you placed.", impact = "Higher values demand a hall you built entirely.")
    double ownedShellShare = 0.5D;
    @ConfigDoc(value = "Largest room that counts as a hall, in cells.", impact = "Higher values accept bigger halls and cost more to check.")
    int roomMaxCells = 4096;
    @ConfigDoc(value = "Room cells checked per tick.", impact = "Higher values finish the room check sooner and cost more per tick.")
    int cellsPerTick = 512;
  }
}
