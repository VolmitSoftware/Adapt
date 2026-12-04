package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArmor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Discovery leading Excavation, third ability: World Armor counts packed dirt, sand, gravel and clay around you as
 * stone while you stand in a shaft you dug yourself.
 */
public final class EarthenArmor extends WorldArmorBonus<EarthenArmor.Config> {
  private static final Set<Id> SOFT = Set.of(Id.minecraft("dirt"), Id.minecraft("coarse_dirt"), Id.minecraft("rooted_dirt"),
      Id.minecraft("packed_mud"), Id.minecraft("mud"), Id.minecraft("grass_block"), Id.minecraft("sand"),
      Id.minecraft("red_sand"), Id.minecraft("gravel"), Id.minecraft("clay"), Id.minecraft("soul_sand"),
      Id.minecraft("soul_soil"));
  private static final Id STONE = Id.minecraft("stone");

  private final Map<UUID, Deque<Dig>> digs = playerState();

  public EarthenArmor(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("packed_mud"));
    requires(DiscoveryArmor.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(share(level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (!SOFT.contains(e.block().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    Deque<Dig> dug = digs.computeIfAbsent(player.uuid(), (UUID ignored) -> new ArrayDeque<>());
    synchronized (dug) {
      dug.addLast(new Dig(e.block().world().uid(), e.block().pos(), System.currentTimeMillis()));
      while (dug.size() > getConfig().rememberedDigs) {
        dug.removeFirst();
      }
    }
  }

  @Override
  protected Rgb moteTint() {
    return new Rgb(134, 96, 67);
  }

  @Override
  protected Id moteFlake() {
    return AdaptParticles.SAND_GRAIN.type();
  }

  @Override
  protected double bonus(PlayerRef player, int level) {
    DiscoveryArmor armor = PairAbility.owned(DiscoveryArmor.ID, DiscoveryArmor.class);
    int armorLevel = armor == null ? 0 : armor.getActiveLevel(player);
    if (armorLevel <= 0 || !inShaft(player)) {
      return 0D;
    }
    double stone = points(STONE) * share(level);
    return extra(player.location(), getConfig().radius, armorLevel,
        (Id type) -> SOFT.contains(type) ? Math.max(0D, stone - points(type)) : 0D);
  }

  /** Whether enough recent digs of the player lie around where they stand. */
  boolean inShaft(PlayerRef player) {
    Deque<Dig> dug = digs.get(player.uuid());
    if (dug == null) {
      return false;
    }
    Loc at = player.location();
    long oldest = System.currentTimeMillis() - getConfig().shaftMemoryMillis;
    int near = 0;
    synchronized (dug) {
      for (Dig dig : dug) {
        BlockPos pos = dig.pos();
        if (dig.at() >= oldest && dig.world().equals(at.world().uid())
            && Math.abs(pos.x() - at.blockX()) <= getConfig().shaftRadius && Math.abs(pos.z() - at.blockZ()) <= getConfig().shaftRadius
            && Math.abs(pos.y() - at.blockY()) <= getConfig().shaftDepth) {
          near++;
        }
      }
    }
    return near >= getConfig().shaftDigs;
  }

  double share(int level) {
    return Math.max(0D, byLevel(getConfig().stoneShareByLevel, level));
  }

  private record Dig(UUID world, BlockPos pos, long at) {
  }

  @ConfigDescription("World Armor counts soft ground as stone while you stand in a shaft you dug.")
  public static class Config extends WorldArmorBonus.Config {
    @ConfigDoc(value = "How much soft ground counts as stone at levels 1, 2 and 3.", impact = "Higher values give more armor in your shaft.")
    double[] stoneShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Soft blocks you broke nearby that make a shaft yours.", impact = "Lower values count shorter digs as shafts.")
    int shaftDigs = 4;
    @ConfigDoc(value = "Horizontal reach of the shaft around you, in blocks.", impact = "Higher values count wider digs.")
    int shaftRadius = 2;
    @ConfigDoc(value = "Vertical reach of the shaft around you, in blocks.", impact = "Higher values count deeper digs.")
    int shaftDepth = 8;
    @ConfigDoc(value = "How long a dig still counts, in milliseconds.", impact = "Higher values keep old shafts yours longer.")
    long shaftMemoryMillis = 600_000L;
    @ConfigDoc(value = "Most digs remembered per player.", impact = "Lower values bound the memory per player.")
    int rememberedDigs = 64;
  }
}
