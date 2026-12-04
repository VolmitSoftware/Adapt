package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockFromToEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Chronos leading Pickaxe, second ability: lava and water near the middle of your field stop flowing until it ends. */
public final class StilledFlow extends PairAbility<StilledFlow.Config> {
  private static final Set<Id> FLUIDS = Set.of(Id.minecraft("lava"), Id.minecraft("water"));

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, this::opened);
  private final Set<StasisKit.Field> announced = ConcurrentHashMap.newKeySet();

  public StilledFlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lava_bucket"));
    requires(ChronosStasisField.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  private void opened(StasisKit.Field field) {
    if (field != null) {
      field.onEnd(() -> announced.remove(field));
      still(field);
    }
  }

  /**
   * Where fluid ticks scale, the water and lava inside stop for every client too, surface and drips included, until
   * the field ends; the cancelled flow below still holds the blocks either way.
   */
  private void still(StasisKit.Field field) {
    PlayerRef owner = AdaptApi.platform().host().player(field.owner());
    int level = owner == null ? 0 : getActiveLevel(owner);
    if (level <= 0) {
      return;
    }
    Loc center = field.center();
    double radius = Math.min(field.radius(), byLevel(getConfig().radiusByLevel, level));
    if (TimePort.current().scaleFluids(center, radius, 0D, Math.max(1, field.ticks()))) {
      field.onEnd(() -> TimePort.current().scaleFluids(center, radius, 1D, 1));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockFromToEvent e) {
    if (!fields.any() || !FLUIDS.contains(e.block().type())) {
      return;
    }
    Loc from = e.block().center();
    Loc to = e.toBlock().center();
    for (StasisKit.Field field : fields.all()) {
      PlayerRef owner = AdaptApi.platform().host().player(field.owner());
      int level = owner == null ? 0 : getActiveLevel(owner);
      double radius = Math.min(field.radius(), byLevel(getConfig().radiusByLevel, level));
      double reach = radius * radius;
      if (level > 0 && (from.sameWorld(field.center()) && (from.distanceSquared(field.center()) <= reach
          || to.distanceSquared(field.center()) <= reach))) {
        fire(owner, null, to, false, new Hold(e, field));
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Hold hold = context(Hold.class);
    if (hold == null || hold.field().ended()) {
      return Outcome.MISSED;
    }
    hold.event().setCancelled(true);
    return announced.add(hold.field()) ? Outcome.INSTANT : Outcome.MISSED;
  }

  private record Hold(BlockFromToEvent event, StasisKit.Field field) {
  }

  @ConfigDescription("Lava and water inside your own field stop flowing until it ends.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from the field's middle where fluids hold at levels 1, 2 and 3; never past the field.", impact = "Higher values still more of a lava pocket.")
    double[] radiusByLevel = {6D, 8D, 10D};
  }
}
