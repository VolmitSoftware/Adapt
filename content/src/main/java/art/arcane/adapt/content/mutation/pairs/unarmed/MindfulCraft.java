package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.item.MaxDurability;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Crafting, second ability: Meditating beside a crafting table you placed charges your next tool or
 * armor made there with extra durability, as a Masterwork roll would add.
 */
public final class MindfulCraft extends MeditationAbility<MindfulCraft.Config> {
  private static final Id MINDFUL = Id.adapt("unarmed/mindful_craft");
  private static final int CHARGE_GLOW_TICKS = 6000;
  private static final Id TABLE = Id.minecraft("crafting_table");
  private final Map<UUID, Integer> seconds = new ConcurrentHashMap<>();
  private final Map<UUID, Charge> charges = new ConcurrentHashMap<>();

  public MindfulCraft(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("loom"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().secondsByLevel, level) * 1000D, 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 2);
  }

  @Override
  protected boolean pulse(PlayerRef player, int level) {
    if (charges.containsKey(player.uuid())) {
      return false;
    }
    BlockRef table = table(player.location());
    if (table == null) {
      seconds.remove(player.uuid());
      return false;
    }
    int sat = seconds.merge(player.uuid(), 1, Integer::sum);
    int needed = byLevel(getConfig().secondsByLevel, level);
    if (sat < needed) {
      ScreenPort.current().resultBar(player, table, sat / (float) needed, 30);
      return false;
    }
    seconds.remove(player.uuid());
    double bonus = byLevel(getConfig().bonusByLevel, level);
    charges.put(player.uuid(), new Charge(table.center(), bonus));
    ScreenPort.current().resultBar(player, table, (float) (1D + bonus), CHARGE_GLOW_TICKS);
    AnchorPort.current().place(table.center(), new AnchorSpec(MINDFUL, player.uuid().toString(),
        FxCue.of(UnarmedDeclarations.cue("mindful")), CHARGE_GLOW_TICKS, false));
    cue(table.center().add(0D, 0.6D, 0D), FxCue.of(UnarmedDeclarations.cue("mindful")), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.ENCHANT, 12, 0.3D, 0.3D, 0.3D, 0.3D, 0D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1.2F));
    return true;
  }

  @Override
  protected void idle(PlayerRef player) {
    seconds.remove(player.uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    Charge charge = charges.get(player.uuid());
    ItemRef result = e.currentItem();
    if (charge == null || e.isCancelled() || result == null || result.isEmpty()
        || (!ItemKinds.isTool(result) && !Armor.is(result))
        || !charge.table().sameWorld(player.location())
        || charge.table().distanceSquared(player.location()) > getConfig().tableReach * getConfig().tableReach) {
      return;
    }
    charges.remove(player.uuid());
    ScreenPort.current().resultBar(player, player.world().blockAt(charge.table()), 0F, 1);
    ItemRef made = result.copy();
    int max = Math.max(1, MaxDurability.of(made));
    MaxDurability.set(made, max + (int) Math.round(max * charge.bonus()));
    e.setCurrentItem(made);
  }

  private @Nullable BlockRef table(Loc at) {
    int reach = getConfig().tableReach;
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dy = -1; dy <= 1; dy++) {
        for (int dz = -reach; dz <= reach; dz++) {
          BlockRef block = at.world().blockAt(at.blockX() + dx, at.blockY() + dy, at.blockZ() + dz);
          if (TABLE.equals(block.type()) && Mutations.farmed(block)) {
            return block;
          }
        }
      }
    }
    return null;
  }

  private record Charge(Loc table, double bonus) {
  }

  @ConfigDescription("Meditating beside a crafting table you placed charges the next tool or armor made there with extra durability.")
  public static class Config extends MeditationAbility.Config {
    @ConfigDoc(value = "Seconds of Meditation that charge the table at levels 1, 2 and 3.", impact = "Lower values charge sooner.")
    int[] secondsByLevel = {10, 8, 5};
    @ConfigDoc(value = "Extra maximum durability the charged craft gets at levels 1, 2 and 3.", impact = "Higher values make sturdier gear.")
    double[] bonusByLevel = {0.1D, 0.2D, 0.3D};
    @ConfigDoc(value = "Blocks around you searched for your crafting table, and how near it you must craft.", impact = "Higher values accept a table farther away.")
    int tableReach = 3;
  }
}
