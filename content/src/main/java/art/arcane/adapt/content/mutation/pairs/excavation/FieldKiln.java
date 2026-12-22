package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBatches;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Crafting, first ability: the spade key lights or banks a kiln on your shovel. While it is lit the
 * drops of your digs come out fired: concrete powder set, sand as glass, and from level 2 clay as terracotta and clay
 * balls as bricks. Everything except concrete powder burns fuel from your inventory at furnace rates.
 */
public final class FieldKiln extends PairAbility<FieldKiln.Config> {
  private static final DataKey<Boolean> LIT = DataKey.adapt("excavation/field_kiln", DataCodecs.BOOLEAN);
  private static final List<String> COLORS = List.of("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink",
      "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");
  private static final String COLOR = "*";
  private final Map<UUID, Integer> heat = new ConcurrentHashMap<>();
  private Subscription bound = Subscription.NONE;
  private Subscription stage = Subscription.NONE;

  public FieldKiln(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("furnace"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    List<String> fired = new ArrayList<>();
    for (Conversion conversion : conversions(level)) {
      String name = pretty(conversion.output().replace(COLOR + "_", ""));
      if (!fired.contains(name)) {
        fired.add(name);
      }
    }
    statLore(v, String.join(", ", fired), 1);
    statLore(v, byLevel(getConfig().itemsPerCoalByLevel, level), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    stage = SpoilDrops.stage(SpoilDrops.KILN, this::work);
    ExcavationBatches.onDrops(getId(), (PlayerRef player, List<ItemEntityRef> items) -> {
      if (!items.isEmpty()) {
        SpoilDrops.run(player, items.getFirst().location(), false, items);
      }
    });
    bound = BindingRoute.on(this, ExcavationDeclarations.SPADE, this::press);
  }

  @Override
  public void unregister() {
    bound.cancel();
    stage.cancel();
    ExcavationBatches.stop(getId());
    heat.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    heat.remove(e.player().uuid());
  }

  // ------------------------------------------------------------------- toggle

  /** The gesture without the mod, or while the spade key still follows swap hands: swap hands, not sneaking. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !BindingRoute.vanilla(player, ExcavationDeclarations.SPADE) || !holds(player)) {
      return;
    }
    press(player);
    e.setCancelled(true);
  }

  private boolean holds(PlayerRef player) {
    return player.isOnline() && !player.isSneaking() && getActiveLevel(player) > 0
        && ShovelInHand.resolve(player) != null;
  }

  private void press(PlayerRef player) {
    if (holds(player)) {
      fire(player, null, player.location(), false, new Toggle());
    }
  }

  private record Toggle() {
  }

  boolean lit(PlayerRef player) {
    Boolean stored = player.data().get(LIT);
    return stored != null && stored;
  }

  // -------------------------------------------------------------------- firing

  private void work(PlayerRef player, Loc at, boolean farmed, List<ItemEntityRef> items) {
    int level = getActiveLevel(player);
    if (level <= 0 || !lit(player) || ShovelInHand.resolve(player) == null) {
      return;
    }
    for (ItemEntityRef drop : items) {
      if (find(conversions(level), drop.item().type()) != null) {
        fire(player, null, at, farmed, new Batch(items));
        return;
      }
    }
  }

  private record Batch(List<ItemEntityRef> items) {
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (context(Toggle.class) != null) {
      return toggle(player);
    }
    Batch batch = context(Batch.class);
    if (batch == null) {
      return Outcome.MISSED;
    }
    List<Conversion> table = conversions(use.level());
    Id made = null;
    Loc where = null;
    for (ItemEntityRef drop : new ArrayList<>(batch.items())) {
      ItemRef item = drop.item();
      Conversion conversion = find(table, item.type());
      if (conversion == null) {
        continue;
      }
      int fired = conversion.fuel() ? burn(player, item.amount(), use.level()) : item.amount();
      if (fired <= 0) {
        continue;
      }
      Id output = conversion.result(item.type());
      ItemRef product = AdaptApi.platform().host().items().create(output, fired);
      if (fired >= item.amount()) {
        drop.setItem(product);
      } else {
        drop.setItem(item.copyWithAmount(item.amount() - fired));
        batch.items().add(drop.world().dropItemNaturally(drop.location().position(), product));
      }
      made = output;
      where = drop.location();
    }
    if (made == null) {
      return Outcome.MISSED;
    }
    Id block = made;
    ExcavationFidelity.cue(this, where, "field_kiln", FxArgs.builder().id("block", block).build(), FxPriority.AMBIENT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.particle(Particles.FLAME, 3, 0, 0.2D, 0, 0.2D, 0.02D)
            .particle(Particles.SMOKE, 3, 0, 0.3D, 0, 0.2D, 0.02D).sound(Sounds.BLOCK_FURNACE_FIRE_CRACKLE, 0.3F, 1.2F));
    return Outcome.QUIET;
  }

  private Outcome toggle(PlayerRef player) {
    boolean lit = !lit(player);
    player.data().set(LIT, lit);
    if (!lit) {
      heat.remove(player.uuid());
    }
    HudStatus.toggle(player.uuid(), this, lit);
    HudStatus.show(player, this, Text.key(PairMessages.signatureKey(getSlot()) + (lit ? ".lit" : ".banked")));
    ExcavationFidelity.cue(this, player.eyeLocation().add(0D, -0.6D, 0D), "field_kiln",
        FxArgs.builder().flag("toggle", true).flag("lit", lit).build(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(lit ? Particles.FLAME : Particles.SMOKE, 4, 0, 0.1D, 0, 0.15D, 0.02D)
            .sound(lit ? Sounds.BLOCK_FURNACE_FIRE_CRACKLE : Sounds.BLOCK_FIRE_EXTINGUISH, 0.4F, lit ? 1.0F : 1.4F));
    return Outcome.QUIET;
  }

  /**
   * Pays heat for up to {@code wanted} items, lighting one more fuel from the inventory each time the heat runs out;
   * returns how many items the heat covered.
   */
  private int burn(PlayerRef player, int wanted, int level) {
    int fired = 0;
    int held = heat.getOrDefault(player.uuid(), 0);
    int perCoal = byLevel(getConfig().itemsPerCoalByLevel, level);
    while (fired < wanted) {
      if (held <= 0) {
        int added = light(player, perCoal);
        if (added <= 0) {
          break;
        }
        held += added;
      }
      int use = Math.min(held, wanted - fired);
      held -= use;
      fired += use;
    }
    if (held > 0) {
      heat.put(player.uuid(), held);
    } else {
      heat.remove(player.uuid());
    }
    return fired;
  }

  /** Burns one fuel from the inventory and returns the items it fires, scaled from coal's {@code itemsPerCoal}; 0 when none. */
  private int light(PlayerRef player, int perCoal) {
    for (Map.Entry<Id, Integer> fuel : fuels().entrySet()) {
      if (player.inventory().removeItem(fuel.getKey(), 1) > 0) {
        return Math.max(1, fuel.getValue() * perCoal / Math.max(1, getConfig().coalItems));
      }
    }
    return 0;
  }

  private Map<Id, Integer> fuels() {
    Map<Id, Integer> fuels = new LinkedHashMap<>();
    for (String entry : getConfig().fuelItems) {
      String[] parts = entry.split("=");
      if (parts.length == 2) {
        fuels.put(Id.minecraft(parts[0].trim()), Integer.parseInt(parts[1].trim()));
      }
    }
    return fuels;
  }

  // -------------------------------------------------------------- conversions

  private record Conversion(String input, String output, boolean fuel) {
    /** The item {@code type} turns into: a colour wildcard keeps the colour of its input. */
    Id result(Id type) {
      if (!input.startsWith(COLOR)) {
        return Id.minecraft(output);
      }
      String color = type.path().substring(0, type.path().length() - input.length() + COLOR.length());
      return Id.minecraft(output.replace(COLOR, color));
    }

    boolean matches(Id type) {
      if (!type.isMinecraft()) {
        return false;
      }
      if (!input.startsWith(COLOR)) {
        return input.equals(type.path());
      }
      String tail = input.substring(COLOR.length());
      return type.path().endsWith(tail) && COLORS.contains(type.path().substring(0, type.path().length() - tail.length()));
    }
  }

  private List<Conversion> conversions(int level) {
    List<Conversion> table = new ArrayList<>();
    for (String entry : getConfig().conversions) {
      String[] parts = entry.split(">|@");
      if (parts.length == 4 && Integer.parseInt(parts[2].trim()) <= level) {
        table.add(new Conversion(parts[0].trim(), parts[1].trim(), Boolean.parseBoolean(parts[3].trim())));
      }
    }
    return table;
  }

  private static Conversion find(List<Conversion> table, Id type) {
    for (Conversion conversion : table) {
      if (conversion.matches(type)) {
        return conversion;
      }
    }
    return null;
  }

  private static String pretty(String path) {
    String spaced = path.replace('_', ' ');
    return spaced.substring(0, 1).toUpperCase(Locale.ROOT) + spaced.substring(1);
  }

  @ConfigDescription("While the kiln is lit, the drops of your shovel digs come out fired and burn fuel from your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "What the kiln fires as input>output@level@fuel entries; a * stands for any dye colour and carries over.",
        impact = "Add entries to fire more drops; fuel false skips the fuel cost.")
    String[] conversions = {"*_concrete_powder>*_concrete@1@false", "sand>glass@1@true", "red_sand>glass@1@true",
        "clay>terracotta@2@true", "clay_ball>brick@2@true"};
    @ConfigDoc(value = "Items one fuel fires at the furnace rate, as item=count entries, tried in order.",
        impact = "Higher counts make that fuel go further.")
    String[] fuelItems = {"coal=8", "charcoal=8", "coal_block=80", "blaze_rod=12", "dried_kelp_block=20"};
    @ConfigDoc(value = "Items one coal fires at the furnace rate, the scale fuelItems and itemsPerCoalByLevel are measured against.",
        impact = "Changing it rescales every fuel's worth.")
    int coalItems = 8;
    @ConfigDoc(value = "Items one coal fires at levels 1, 2 and 3.", impact = "Higher values fire more per coal.")
    int[] itemsPerCoalByLevel = {8, 8, 16};
  }
}
