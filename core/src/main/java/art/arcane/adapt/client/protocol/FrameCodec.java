package art.arcane.adapt.client.protocol;

import art.arcane.adapt.engine.notification.HudSlot;
import art.arcane.adapt.client.view.AdaptationView;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.MutationCandidate;
import art.arcane.adapt.client.view.MutationEntry;
import art.arcane.adapt.client.view.MutationSide;
import art.arcane.adapt.client.view.MutationSpreadView;
import art.arcane.adapt.client.view.MutationWords;
import art.arcane.adapt.api.insight.InsightBond;
import art.arcane.adapt.api.insight.InsightKind;
import art.arcane.adapt.client.view.KeptView;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.PlayerAccess;
import art.arcane.adapt.client.view.PlayerDelta;
import art.arcane.adapt.client.view.PlayerHeader;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.PreferenceChoiceView;
import art.arcane.adapt.client.view.PreferenceGroupView;
import art.arcane.adapt.client.view.PreferenceKey;
import art.arcane.adapt.client.view.PreferenceOwner;
import art.arcane.adapt.client.view.PreferenceValue;
import art.arcane.adapt.client.view.PreferenceView;
import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.client.view.RequirementView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.ShortNameView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.client.view.MasteryView;
import art.arcane.adapt.client.view.ToolView;
import art.arcane.adapt.client.view.SpendView;
import art.arcane.adapt.client.view.GroupLabelView;
import art.arcane.adapt.client.view.XpGuideView;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuSkin;

import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Binary form of every frame: one opcode byte, then the fields in declaration order. Unsigned varints carry counts,
 * levels and ids; fixed big-endian ints carry values that may be negative; strings are UTF-8 with a varint length;
 * maps are written as key-sorted entry lists. Every count and length is bounded by {@link FrameLimits}.
 */
public final class FrameCodec {
  public static final int S2C_ACCEPT = 1;
  public static final int S2C_CATALOG = 2;
  public static final int S2C_PLAYER = 3;
  public static final int S2C_PLAYER_UPDATE = 4;
  public static final int S2C_OPEN_ROUTE = 5;
  public static final int S2C_PANEL_OPEN = 6;
  public static final int S2C_PANEL_UPDATE = 7;
  public static final int S2C_PANEL_CLOSE = 8;
  public static final int S2C_HUD_PUBLISH = 9;
  public static final int S2C_HUD_CLEAR = 10;
  public static final int S2C_HUD_STATUS = 11;
  public static final int S2C_XP_EARNED = 12;
  public static final int S2C_TOAST = 13;
  public static final int S2C_CUSTOM_ITEMS = 14;
  public static final int S2C_FEEDBACK = 15;
  public static final int S2C_HUD_CLEAR_ALL = 16;
  public static final int S2C_MUTATE_OFFERS = 17;
  public static final int S2C_MUTATION_KEPT = 18;
  public static final int S2C_MUTATION_TOOLS = 19;
  public static final int S2C_MUTATION_SPREAD = 20;
  public static final int S2C_XP_GUIDES = 21;
  public static final int S2C_SPENDING = 22;
  public static final int S2C_SKILL_TOAST = 23;
  public static final int S2C_GROUP_LABELS = 24;
  public static final int S2C_SHORT_NAMES = 25;
  public static final int S2C_ADAPTATION_RECIPES = 26;
  public static final int S2C_ASSET_MANIFEST = 27;
  public static final int S2C_INSIGHT_TARGET = 28;
  public static final int S2C_INSIGHT_VITALS = 29;
  public static final int S2C_INSIGHT_MARKS = 30;
  public static final int S2C_INSIGHT_CLEAR = 31;
  public static final int C2S_HELLO = 32;
  public static final int C2S_LEARN = 33;
  public static final int C2S_UNLEARN = 34;
  public static final int C2S_SET_PREFERENCE = 35;
  public static final int C2S_RESET_PREFERENCE = 36;
  public static final int C2S_OPEN = 37;
  public static final int C2S_PANEL_CLICK = 38;
  public static final int C2S_PANEL_INPUT = 39;
  public static final int C2S_PANEL_CLOSED = 40;
  public static final int C2S_JUMP_KEY = 41;
  public static final int C2S_MUTATE = 42;
  public static final int C2S_MUTATION_REQUEST = 43;
  public static final int C2S_UNMUTATE = 44;
  public static final int C2S_ASSET_REQUEST = 45;
  public static final int S2C_ASSET = 46;
  public static final int S2C_SKIN_OPEN = 47;
  public static final int S2C_SKIN_UPDATE = 48;
  public static final int C2S_SKIN_INPUT = 49;
  public static final int S2C_PANEL_OPEN_DRESSED = 50;
  public static final int S2C_PANEL_UPDATE_DRESSED = 51;
  public static final int S2C_SKILL_GUIDES = 52;
  public static final int C2S_MASTERWORK = 53;
  public static final int C2S_UNMASTERWORK = 54;
  public static final int C2S_BUY_MASTERY = 55;
  public static final int C2S_OPEN_MASTERY = 56;
  private static final int GUIDE_LINE = 0;
  private static final int GUIDE_RECIPE = 1;
  private static final int GUIDE_STEP = 2;
  private static final int GUIDE_ROW = 3;
  /** Bars travel in thousandths. */
  private static final int PROGRESS_STEPS = 1000;
  private static final int ROUTE_SKILLS = 0;
  private static final int ROUTE_SKILL = 1;
  private static final int ROUTE_ADAPTATION = 2;
  private static final int ROUTE_MUTATE = 3;
  private static final int ROUTE_GUIDE = 4;
  private static final int ROUTE_MASTERWORK = 5;
  private static final int ROUTE_MUTATE_LEADS = 6;
  private static final int ID = FrameLimits.MAX_ID_BYTES;
  private static final int TEXT = FrameLimits.MAX_TEXT_BYTES;

  private FrameCodec() {
  }

  private static void writeBuild(FrameWriter out, BuildStamp build) {
    out.string(build.adaptVersion(), ID);
    out.string(build.buildId(), ID);
    out.string(build.loader(), ID);
    out.string(build.minecraftVersion(), ID);
    out.list(List.copyOf(build.declarations().entrySet()), FrameLimits.MAX_DECLARATION_NAMESPACES,
        (FrameWriter writer, Map.Entry<String, String> entry) -> {
          writer.string(entry.getKey(), ID);
          writer.string(entry.getValue(), ID);
        });
  }

  private static BuildStamp readBuild(FrameReader in) {
    String adaptVersion = in.string(ID);
    String buildId = in.string(ID);
    String loader = in.string(ID);
    String minecraftVersion = in.string(ID);
    Map<String, String> declarations = new LinkedHashMap<>();
    for (Map.Entry<String, String> entry : in.list(FrameLimits.MAX_DECLARATION_NAMESPACES,
        (FrameReader reader) -> Map.entry(reader.string(ID), reader.string(ID)))) {
      if (declarations.put(entry.getKey(), entry.getValue()) != null) {
        throw new IllegalArgumentException("namespace " + entry.getKey() + " declared twice");
      }
    }
    return new BuildStamp(adaptVersion, buildId, loader, minecraftVersion, declarations);
  }

  public static byte[] encodeClient(ClientFrame frame) throws ClientProtocolException {
    Objects.requireNonNull(frame, "frame");
    FrameWriter out = new FrameWriter(64, ClientProtocol.VERSION);
    try {
      switch (frame) {
        case ClientFrame.Hello hello -> {
          out.u8(C2S_HELLO);
          out.varInt(hello.version());
          out.varInt(hello.capabilityMask());
          writeBuild(out, hello.build());
        }
        case ClientFrame.Learn learn -> {
          out.u8(C2S_LEARN);
          out.string(learn.adaptationId(), ID);
          out.varInt(learn.level());
          out.varLong(learn.catalogRevision());
        }
        case ClientFrame.Unlearn unlearn -> {
          out.u8(C2S_UNLEARN);
          out.string(unlearn.adaptationId(), ID);
          out.varInt(unlearn.level());
          out.varLong(unlearn.catalogRevision());
        }
        case ClientFrame.SetPreference set -> {
          out.u8(C2S_SET_PREFERENCE);
          out.enumValue(set.owner());
          out.string(set.ownerId(), ID);
          out.string(set.preferenceId(), ID);
          out.string(set.value(), ID);
        }
        case ClientFrame.ResetPreference reset -> {
          out.u8(C2S_RESET_PREFERENCE);
          out.enumValue(reset.owner());
          out.string(reset.ownerId(), ID);
        }
        case ClientFrame.Open open -> {
          out.u8(C2S_OPEN);
          writeRoute(out, open.route());
        }
        case ClientFrame.PanelClick click -> {
          out.u8(C2S_PANEL_CLICK);
          out.varInt(click.sessionId());
          out.varInt(click.revision());
          out.varInt(click.slot());
          out.enumValue(click.click());
        }
        case ClientFrame.PanelInput input -> {
          out.u8(C2S_PANEL_INPUT);
          out.varInt(input.sessionId());
          out.varInt(input.revision());
          out.varInt(input.slot());
          out.string(input.text(), FrameLimits.MAX_INPUT_BYTES);
        }
        case ClientFrame.SkinInput input -> {
          out.u8(C2S_SKIN_INPUT);
          out.varInt(input.skinId());
          out.varInt(input.slot());
          out.string(input.text(), FrameLimits.MAX_INPUT_BYTES);
        }
        case ClientFrame.PanelClosed closed -> {
          out.u8(C2S_PANEL_CLOSED);
          out.varInt(closed.sessionId());
        }
        case ClientFrame.JumpKey jump -> {
          out.u8(C2S_JUMP_KEY);
          out.bool(jump.down());
        }
        case ClientFrame.Mutate mutate -> {
          out.u8(C2S_MUTATE);
          out.string(mutate.skillId(), ID);
        }
        case ClientFrame.MutationRequest request -> {
          out.u8(C2S_MUTATION_REQUEST);
          out.string(request.lead(), ID);
          out.string(request.partner(), ID);
          out.bool(request.confirm());
        }
        case ClientFrame.Unmutate unmutate -> {
          out.u8(C2S_UNMUTATE);
          out.string(unmutate.skillId(), ID);
        }
        case ClientFrame.Masterwork masterwork -> {
          out.u8(C2S_MASTERWORK);
          out.string(masterwork.skillId(), ID);
        }
        case ClientFrame.Unmasterwork unmasterwork -> {
          out.u8(C2S_UNMASTERWORK);
          out.string(unmasterwork.skillId(), ID);
        }
        case ClientFrame.BuyMastery buy -> {
          out.u8(C2S_BUY_MASTERY);
          out.string(buy.skillId(), ID);
          out.string(buy.masteryId(), ID);
        }
        case ClientFrame.OpenMastery open -> {
          out.u8(C2S_OPEN_MASTERY);
          out.string(open.skillId(), ID);
          out.string(open.masteryId(), ID);
        }
        case ClientFrame.AssetRequest request -> {
          out.u8(C2S_ASSET_REQUEST);
          out.list(request.resources(), FrameLimits.MAX_ASSET_REQUEST, FrameCodec::writeId);
        }
      }
    } catch (IllegalArgumentException exception) {
      throw new ClientProtocolException("cannot encode client frame: " + exception.getMessage(), exception);
    }
    return finish(out, FrameLimits.MAX_C2S_BYTES, "client");
  }

  public static ClientFrame decodeClient(byte[] frame) throws ClientProtocolException {
    Objects.requireNonNull(frame, "frame");
    checkSize(frame.length, FrameLimits.MAX_C2S_BYTES, "client");
    FrameReader in = new FrameReader(frame, ClientProtocol.VERSION);
    try {
      int opcode = in.u8();
      ClientFrame decoded = switch (opcode) {
        case C2S_HELLO -> new ClientFrame.Hello(in.varInt(), in.varInt(), readBuild(in));
        case C2S_LEARN -> new ClientFrame.Learn(in.string(ID), in.varInt(), in.varLong());
        case C2S_UNLEARN -> new ClientFrame.Unlearn(in.string(ID), in.varInt(), in.varLong());
        case C2S_SET_PREFERENCE -> new ClientFrame.SetPreference(in.enumValue(PreferenceOwner.class), in.string(ID),
            in.string(ID), in.string(ID));
        case C2S_RESET_PREFERENCE -> new ClientFrame.ResetPreference(in.enumValue(PreferenceOwner.class), in.string(ID));
        case C2S_OPEN -> new ClientFrame.Open(readRoute(in));
        case C2S_PANEL_CLICK -> new ClientFrame.PanelClick(in.varInt(), in.varInt(), in.varInt(),
            in.enumValue(ClickKind.class));
        case C2S_PANEL_INPUT -> new ClientFrame.PanelInput(in.varInt(), in.varInt(), in.varInt(),
            in.string(FrameLimits.MAX_INPUT_BYTES));
        case C2S_PANEL_CLOSED -> new ClientFrame.PanelClosed(in.varInt());
        case C2S_SKIN_INPUT -> new ClientFrame.SkinInput(in.varInt(), in.varInt(), in.string(FrameLimits.MAX_INPUT_BYTES));
        case C2S_JUMP_KEY -> new ClientFrame.JumpKey(in.bool());
        case C2S_MUTATE -> new ClientFrame.Mutate(in.string(ID));
        case C2S_MUTATION_REQUEST -> new ClientFrame.MutationRequest(in.string(ID), in.string(ID), in.bool());
        case C2S_UNMUTATE -> new ClientFrame.Unmutate(in.string(ID));
        case C2S_MASTERWORK -> new ClientFrame.Masterwork(in.string(ID));
        case C2S_UNMASTERWORK -> new ClientFrame.Unmasterwork(in.string(ID));
        case C2S_BUY_MASTERY -> new ClientFrame.BuyMastery(in.string(ID), in.string(ID));
        case C2S_OPEN_MASTERY -> new ClientFrame.OpenMastery(in.string(ID), in.string(ID));
        case C2S_ASSET_REQUEST -> new ClientFrame.AssetRequest(in.list(FrameLimits.MAX_ASSET_REQUEST, FrameCodec::readId));
        default -> throw new IllegalArgumentException("unknown client opcode " + opcode);
      };
      in.expectEnd();
      return decoded;
    } catch (IllegalArgumentException exception) {
      throw new ClientProtocolException("malformed client frame: " + exception.getMessage(), exception);
    }
  }

  /**
   * The frame in the form of wire {@code version}, the session's negotiated one; fields a version does not carry are
   * left out.
   */
  public static byte[] encodeServer(ServerFrame frame, int version) throws ClientProtocolException {
    Objects.requireNonNull(frame, "frame");
    FrameWriter out = new FrameWriter(256, version);
    try {
      switch (frame) {
        case ServerFrame.Accept accept -> {
          out.u8(S2C_ACCEPT);
          out.varInt(accept.version());
          out.enumValue(accept.server().tier());
          writeBuild(out, accept.server().build());
          out.varInt(accept.server().capabilityMask());
        }
        case ServerFrame.Catalog catalog -> {
          out.u8(S2C_CATALOG);
          writeCatalog(out, catalog.catalog());
        }
        case ServerFrame.Player player -> {
          out.u8(S2C_PLAYER);
          writePlayer(out, player.player());
        }
        case ServerFrame.PlayerUpdate update -> {
          out.u8(S2C_PLAYER_UPDATE);
          writeDelta(out, update.delta());
        }
        case ServerFrame.OpenRoute open -> {
          out.u8(S2C_OPEN_ROUTE);
          writeRoute(out, open.route());
        }
        case ServerFrame.PanelOpen open -> {
          out.u8(open.panel().dress() == null ? S2C_PANEL_OPEN : S2C_PANEL_OPEN_DRESSED);
          writePanel(out, open.panel());
        }
        case ServerFrame.PanelUpdate update -> {
          out.u8(update.panel().dress() == null ? S2C_PANEL_UPDATE : S2C_PANEL_UPDATE_DRESSED);
          writePanel(out, update.panel());
        }
        case ServerFrame.PanelClose close -> {
          out.u8(S2C_PANEL_CLOSE);
          out.varInt(close.sessionId());
        }
        case ServerFrame.SkinOpen open -> {
          out.u8(S2C_SKIN_OPEN);
          writeSkin(out, open.skin());
        }
        case ServerFrame.SkinUpdate update -> {
          out.u8(S2C_SKIN_UPDATE);
          writeSkin(out, update.skin());
        }
        case ServerFrame.HudPublish publish -> {
          out.u8(S2C_HUD_PUBLISH);
          out.string(publish.purpose(), ID);
          out.i32(publish.priority());
          out.varLong(publish.ttlMillis());
          out.list(publish.slots(), FrameLimits.MAX_HUD_SLOTS, FrameWriter::enumValue);
          out.string(publish.text(), TEXT);
          if (version >= ClientProtocol.HUD_COMPONENT_VERSION) {
            out.bool(publish.componentJson() != null);
            if (publish.componentJson() != null) {
              out.string(publish.componentJson(), TEXT);
            }
          }
        }
        case ServerFrame.HudClear clear -> {
          out.u8(S2C_HUD_CLEAR);
          out.string(clear.purpose(), ID);
        }
        case ServerFrame.HudStatus status -> {
          out.u8(S2C_HUD_STATUS);
          out.string(status.purpose(), ID);
          out.enumValue(status.glyph());
          out.string(status.skillId(), ID);
          writeIcon(out, status.icon());
          out.string(status.label(), TEXT);
          out.varLong(status.startedAtMillis());
          out.varLong(status.durationMillis());
          out.varInt(status.stacks());
          out.varInt(status.maxStacks());
          out.bool(status.lit());
        }
        case ServerFrame.HudClearAll ignored -> out.u8(S2C_HUD_CLEAR_ALL);
        case ServerFrame.XpEarned xp -> {
          out.u8(S2C_XP_EARNED);
          out.string(xp.skillId(), ID);
          out.f64(xp.amount());
          out.f64(xp.totalXp());
          out.varInt(xp.level());
          out.f64(xp.progress());
        }
        case ServerFrame.Toast toast -> {
          boolean plain = toast.plain() == toast;
          out.u8(plain ? S2C_TOAST : S2C_SKILL_TOAST);
          out.enumValue(toast.kind() == ToastKind.MASTERWORK && out.version() < ClientProtocol.MASTERWORK_VERSION
              ? ToastKind.SIGNATURE : toast.kind());
          writeIcon(out, toast.icon());
          out.string(toast.title(), TEXT);
          out.string(toast.body(), TEXT);
          if (!plain) {
            out.string(toast.skillId(), ID);
          }
        }
        case ServerFrame.CustomItems items -> {
          out.u8(S2C_CUSTOM_ITEMS);
          out.list(items.items(), FrameLimits.MAX_ITEMS, FrameCodec::writeItem);
        }
        case ServerFrame.Feedback feedback -> {
          out.u8(S2C_FEEDBACK);
          out.enumValue(feedback.kind());
          out.string(feedback.text(), TEXT);
        }
        case ServerFrame.InsightTarget target -> {
          out.u8(S2C_INSIGHT_TARGET);
          writeInsight(out, target);
        }
        case ServerFrame.InsightVitals vitals -> {
          out.u8(S2C_INSIGHT_VITALS);
          out.i32(vitals.entityId());
          out.f64(vitals.health());
          out.f64(vitals.absorption());
        }
        case ServerFrame.InsightMarks marks -> {
          out.u8(S2C_INSIGHT_MARKS);
          out.list(marks.marks(), FrameLimits.MAX_INSIGHT_MARKS, FrameCodec::writeMark);
        }
        case ServerFrame.InsightClear ignored -> out.u8(S2C_INSIGHT_CLEAR);
        case ServerFrame.MutateOffers offers -> {
          out.u8(S2C_MUTATE_OFFERS);
          out.list(offers.skillIds(), FrameLimits.MAX_SKILLS, FrameCodec::writeId);
        }
        case ServerFrame.MutationKept kept -> {
          out.u8(S2C_MUTATION_KEPT);
          out.string(kept.title(), TEXT);
          out.list(kept.kept(), FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeKept);
        }
        case ServerFrame.MutationTools tools -> {
          out.u8(S2C_MUTATION_TOOLS);
          out.list(tools.tools(), FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeTool);
        }
        case ServerFrame.MutationSpread spread -> {
          out.u8(S2C_MUTATION_SPREAD);
          writeSpread(out, spread.spread());
        }
        case ServerFrame.XpGuides guides -> {
          out.u8(S2C_XP_GUIDES);
          out.string(guides.title(), TEXT);
          out.list(guides.guides(), FrameLimits.MAX_SKILLS, FrameCodec::writeGuide);
        }
        case ServerFrame.Spending spending -> {
          out.u8(S2C_SPENDING);
          out.bool(spending.inactiveSkills());
          out.list(spending.spends(), FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeSpend);
        }
        case ServerFrame.GroupLabels labels -> {
          out.u8(S2C_GROUP_LABELS);
          out.list(labels.skills(), FrameLimits.MAX_SKILLS, FrameCodec::writeGroupLabels);
        }
        case ServerFrame.ShortNames names -> {
          out.u8(S2C_SHORT_NAMES);
          out.list(names.names(), FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeShortName);
        }
        case ServerFrame.AdaptationRecipes recipes -> {
          out.u8(S2C_ADAPTATION_RECIPES);
          out.list(recipes.recipes(), FrameLimits.MAX_RECIPES, FrameCodec::writeRecipe);
        }
        case ServerFrame.SkillGuides guides -> {
          out.u8(S2C_SKILL_GUIDES);
          out.string(guides.title(), TEXT);
          out.list(guides.guides(), FrameLimits.MAX_SKILLS, FrameCodec::writeSkillGuide);
        }
        case ServerFrame.AssetManifest manifest -> {
          out.u8(S2C_ASSET_MANIFEST);
          out.list(manifest.assets(), FrameLimits.MAX_ASSETS, FrameCodec::writeAssetRef);
        }
        case ServerFrame.Asset asset -> {
          out.u8(S2C_ASSET);
          out.string(asset.resource(), ID);
          writeHash(out, asset.hash());
          out.bytes(asset.data(), FrameLimits.MAX_ASSET_BYTES);
        }
      }
    } catch (IllegalArgumentException exception) {
      throw new ClientProtocolException("cannot encode server frame: " + exception.getMessage(), exception);
    }
    return finish(out, FrameLimits.MAX_S2C_BYTES, "server");
  }

  /**
   * Reads a frame written for wire {@code version}; fields that version does not carry read as their empty value. The
   * accept frame reads the same in every version.
   */
  public static ServerFrame decodeServer(byte[] frame, int version) throws ClientProtocolException {
    Objects.requireNonNull(frame, "frame");
    checkSize(frame.length, FrameLimits.MAX_S2C_BYTES, "server");
    FrameReader in = new FrameReader(frame, version);
    try {
      int opcode = in.u8();
      ServerFrame decoded = switch (opcode) {
        case S2C_ACCEPT -> new ServerFrame.Accept(in.varInt(), new ServerInfo(in.enumValue(ServerTier.class), readBuild(in), in.varInt()));
        case S2C_CATALOG -> new ServerFrame.Catalog(readCatalog(in));
        case S2C_PLAYER -> new ServerFrame.Player(readPlayer(in));
        case S2C_PLAYER_UPDATE -> new ServerFrame.PlayerUpdate(readDelta(in));
        case S2C_OPEN_ROUTE -> new ServerFrame.OpenRoute(readRoute(in));
        case S2C_PANEL_OPEN -> new ServerFrame.PanelOpen(readPanel(in));
        case S2C_PANEL_UPDATE -> new ServerFrame.PanelUpdate(readPanel(in));
        case S2C_PANEL_OPEN_DRESSED -> new ServerFrame.PanelOpen(readPanel(in).withDress(readDress(in)));
        case S2C_PANEL_UPDATE_DRESSED -> new ServerFrame.PanelUpdate(readPanel(in).withDress(readDress(in)));
        case S2C_PANEL_CLOSE -> new ServerFrame.PanelClose(in.varInt());
        case S2C_SKIN_OPEN -> new ServerFrame.SkinOpen(readSkin(in));
        case S2C_SKIN_UPDATE -> new ServerFrame.SkinUpdate(readSkin(in));
        case S2C_HUD_PUBLISH -> new ServerFrame.HudPublish(in.string(ID), in.i32(), in.varLong(),
            in.list(FrameLimits.MAX_HUD_SLOTS, (FrameReader reader) -> reader.enumValue(HudSlot.class)), in.string(TEXT),
            version >= ClientProtocol.HUD_COMPONENT_VERSION && in.bool() ? in.string(TEXT) : null);
        case S2C_HUD_CLEAR -> new ServerFrame.HudClear(in.string(ID));
        case S2C_HUD_STATUS -> new ServerFrame.HudStatus(in.string(ID), in.enumValue(HudGlyph.class), in.string(ID),
            readIcon(in), in.string(TEXT), in.varLong(), in.varLong(), in.varInt(), in.varInt(), in.bool());
        case S2C_HUD_CLEAR_ALL -> new ServerFrame.HudClearAll();
        case S2C_XP_EARNED -> new ServerFrame.XpEarned(in.string(ID), in.f64(), in.f64(), in.varInt(), in.f64());
        case S2C_TOAST -> new ServerFrame.Toast(in.enumValue(ToastKind.class, ToastKind.GENERIC), readIcon(in), in.string(TEXT),
            in.string(TEXT), "");
        case S2C_SKILL_TOAST -> new ServerFrame.Toast(in.enumValue(ToastKind.class, ToastKind.GENERIC), readIcon(in), in.string(TEXT),
            in.string(TEXT), in.string(ID));
        case S2C_CUSTOM_ITEMS -> new ServerFrame.CustomItems(in.list(FrameLimits.MAX_ITEMS, FrameCodec::readItem));
        case S2C_FEEDBACK -> new ServerFrame.Feedback(in.enumValue(FeedbackKind.class, FeedbackKind.INFO), in.string(TEXT));
        case S2C_INSIGHT_TARGET -> readInsight(in);
        case S2C_INSIGHT_VITALS -> new ServerFrame.InsightVitals(in.i32(), in.f64(), in.f64());
        case S2C_INSIGHT_MARKS -> new ServerFrame.InsightMarks(in.list(FrameLimits.MAX_INSIGHT_MARKS, FrameCodec::readMark));
        case S2C_INSIGHT_CLEAR -> new ServerFrame.InsightClear();
        case S2C_MUTATE_OFFERS -> new ServerFrame.MutateOffers(in.list(FrameLimits.MAX_SKILLS, FrameCodec::readId));
        case S2C_MUTATION_KEPT -> new ServerFrame.MutationKept(in.string(TEXT),
            in.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readKept));
        case S2C_MUTATION_TOOLS -> new ServerFrame.MutationTools(in.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readTool));
        case S2C_MUTATION_SPREAD -> new ServerFrame.MutationSpread(readSpread(in));
        case S2C_XP_GUIDES -> new ServerFrame.XpGuides(in.string(TEXT), in.list(FrameLimits.MAX_SKILLS, FrameCodec::readGuide));
        case S2C_SPENDING -> new ServerFrame.Spending(in.bool(), in.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readSpend));
        case S2C_GROUP_LABELS -> new ServerFrame.GroupLabels(in.list(FrameLimits.MAX_SKILLS, FrameCodec::readGroupLabels));
        case S2C_SHORT_NAMES -> new ServerFrame.ShortNames(in.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readShortName));
        case S2C_ADAPTATION_RECIPES -> new ServerFrame.AdaptationRecipes(in.list(FrameLimits.MAX_RECIPES, FrameCodec::readRecipe));
        case S2C_SKILL_GUIDES -> new ServerFrame.SkillGuides(in.string(TEXT), in.list(FrameLimits.MAX_SKILLS, FrameCodec::readSkillGuide));
        case S2C_ASSET_MANIFEST -> new ServerFrame.AssetManifest(in.list(FrameLimits.MAX_ASSETS, FrameCodec::readAssetRef));
        case S2C_ASSET -> new ServerFrame.Asset(in.string(ID), readHash(in), in.bytes(FrameLimits.MAX_ASSET_BYTES));
        default -> throw new IllegalArgumentException("unknown server opcode " + opcode);
      };
      in.expectEnd();
      return decoded;
    } catch (IllegalArgumentException exception) {
      throw new ClientProtocolException("malformed server frame: " + exception.getMessage(), exception);
    }
  }

  private static byte[] finish(FrameWriter out, int maxBytes, String side) throws ClientProtocolException {
    checkSize(out.size(), maxBytes, side);
    return out.toByteArray();
  }

  private static void checkSize(int size, int maxBytes, String side) throws ClientProtocolException {
    if (size > maxBytes) {
      throw new ClientProtocolException(side + " frame of " + size + " bytes exceeds " + maxBytes);
    }
  }

  private static void writeRoute(FrameWriter out, Route route) {
    switch (route) {
      case Route.Skills ignored -> out.u8(ROUTE_SKILLS);
      case Route.Skill skill -> {
        out.u8(ROUTE_SKILL);
        out.string(skill.skillId(), ID);
      }
      case Route.Adaptation adaptation -> {
        out.u8(ROUTE_ADAPTATION);
        out.string(adaptation.adaptationId(), ID);
      }
      case Route.Mutate mutate -> {
        out.u8(ROUTE_MUTATE);
        out.string(mutate.skillId(), ID);
      }
      case Route.MutateLeads ignored -> out.u8(ROUTE_MUTATE_LEADS);
      case Route.Guide guide -> {
        out.u8(ROUTE_GUIDE);
        out.string(guide.skillId(), ID);
        out.string(guide.pageId(), ID);
      }
      case Route.Masterwork masterwork -> {
        if (out.version() < ClientProtocol.MASTERWORK_PAGE_VERSION) {
          out.u8(ROUTE_SKILL);
        } else {
          out.u8(ROUTE_MASTERWORK);
        }
        out.string(masterwork.skillId(), ID);
      }
    }
  }

  private static Route readRoute(FrameReader in) {
    int kind = in.u8();
    return switch (kind) {
      case ROUTE_SKILLS -> new Route.Skills();
      case ROUTE_SKILL -> new Route.Skill(in.string(ID));
      case ROUTE_ADAPTATION -> new Route.Adaptation(in.string(ID));
      case ROUTE_MUTATE -> new Route.Mutate(in.string(ID));
      case ROUTE_GUIDE -> new Route.Guide(in.string(ID), in.string(ID));
      case ROUTE_MASTERWORK -> new Route.Masterwork(in.string(ID));
      case ROUTE_MUTATE_LEADS -> new Route.MutateLeads();
      default -> throw new IllegalArgumentException("unknown route " + kind);
    };
  }

  private static void writeAssetRef(FrameWriter out, AssetRef asset) {
    out.string(asset.resource(), ID);
    writeHash(out, asset.hash());
  }

  private static AssetRef readAssetRef(FrameReader in) {
    return new AssetRef(in.string(ID), readHash(in));
  }

  /** A SHA-1 hash: written as its 20 raw bytes, read back as lower-case hex. */
  private static void writeHash(FrameWriter out, String hash) {
    byte[] raw = HexFormat.of().parseHex(hash);
    if (raw.length != FrameLimits.ASSET_HASH_BYTES) {
      throw new IllegalArgumentException("hash of " + raw.length + " bytes, expected " + FrameLimits.ASSET_HASH_BYTES);
    }
    out.bytes(raw, FrameLimits.ASSET_HASH_BYTES);
  }

  private static String readHash(FrameReader in) {
    byte[] raw = in.bytes(FrameLimits.ASSET_HASH_BYTES);
    if (raw.length != FrameLimits.ASSET_HASH_BYTES) {
      throw new IllegalArgumentException("hash of " + raw.length + " bytes, expected " + FrameLimits.ASSET_HASH_BYTES);
    }
    return HexFormat.of().formatHex(raw);
  }

  private static void writeIcon(FrameWriter out, IconRef icon) {
    out.string(icon.itemId(), ID);
    out.i32(icon.customModelData());
    out.optionalString(icon.itemModelId(), ID);
    out.optionalString(icon.spriteId(), ID);
  }

  private static IconRef readIcon(FrameReader in) {
    return new IconRef(in.string(ID), in.i32(), in.optionalString(ID), in.optionalString(ID));
  }

  private static void writeText(FrameWriter out, String value) {
    out.string(value, TEXT);
  }

  private static String readText(FrameReader in) {
    return in.string(TEXT);
  }

  private static void writeId(FrameWriter out, String value) {
    out.string(value, ID);
  }

  private static String readId(FrameReader in) {
    return in.string(ID);
  }

  private static void writeLines(FrameWriter out, List<String> lines) {
    out.list(lines, FrameLimits.MAX_LINES, FrameCodec::writeText);
  }

  private static List<String> readLines(FrameReader in) {
    return in.list(FrameLimits.MAX_LINES, FrameCodec::readText);
  }

  private static void writeSpread(FrameWriter out, MutationSpreadView spread) {
    out.string(spread.lead(), ID);
    out.string(spread.partner(), ID);
    out.string(spread.name(), TEXT);
    out.string(spread.summary(), TEXT);
    out.list(spread.mutated(), FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeEntry);
    writeSide(out, spread.leadSide());
    writeSide(out, spread.partnerSide());
    out.list(spread.candidates(), FrameLimits.MAX_SKILLS, FrameCodec::writeCandidate);
    MutationWords words = spread.words();
    for (String word : List.of(words.title(), words.lead(), words.partner(), words.gains(), words.loses(), words.hold(),
        words.permanent(), words.swap(), words.level())) {
      out.string(word, TEXT);
    }
    out.string(spread.mutatedSkillId(), ID);
  }

  private static MutationSpreadView readSpread(FrameReader in) {
    return new MutationSpreadView(in.string(ID), in.string(ID), in.string(TEXT), in.string(TEXT),
        in.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readEntry), readSide(in), readSide(in),
        in.list(FrameLimits.MAX_SKILLS, FrameCodec::readCandidate),
        new MutationWords(in.string(TEXT), in.string(TEXT), in.string(TEXT), in.string(TEXT), in.string(TEXT),
            in.string(TEXT), in.string(TEXT), in.string(TEXT), in.string(TEXT)),
        in.string(ID));
  }

  private static void writeSide(FrameWriter out, MutationSide side) {
    out.string(side.skillId(), ID);
    out.varInt(side.level());
    out.list(side.upgrades(), FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeEntry);
    out.list(side.kept(), FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeEntry);
    out.list(side.tools(), FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeEntry);
    out.list(side.lost(), FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeEntry);
    out.string(side.surplus(), TEXT);
  }

  private static MutationSide readSide(FrameReader in) {
    return new MutationSide(in.string(ID), in.varInt(), in.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readEntry),
        in.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readEntry), in.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readEntry),
        in.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readEntry), in.string(TEXT));
  }

  private static void writeEntry(FrameWriter out, MutationEntry entry) {
    out.string(entry.id(), ID);
    writeIcon(out, entry.icon());
    out.string(entry.name(), TEXT);
    out.string(entry.detail(), TEXT);
    out.varInt(entry.level());
  }

  private static MutationEntry readEntry(FrameReader in) {
    return new MutationEntry(in.string(ID), readIcon(in), in.string(TEXT), in.string(TEXT), in.varInt());
  }

  private static void writeCandidate(FrameWriter out, MutationCandidate candidate) {
    out.string(candidate.skillId(), ID);
    out.varInt(candidate.level());
    out.enumValue(candidate.state());
    out.string(candidate.reason(), TEXT);
  }

  private static MutationCandidate readCandidate(FrameReader in) {
    return new MutationCandidate(in.string(ID), in.varInt(), in.enumValue(MutationCandidate.State.class, MutationCandidate.State.INCOMPATIBLE),
        in.string(TEXT));
  }

  private static void writeKept(FrameWriter out, KeptView kept) {
    out.string(kept.ownerId(), ID);
    out.string(kept.adaptationId(), ID);
    out.varInt(kept.level());
  }

  private static void writeTool(FrameWriter out, ToolView tool) {
    out.string(tool.adaptationId(), ID);
    out.string(tool.toolId(), ID);
    out.string(tool.name(), TEXT);
    writeIcon(out, tool.icon());
    out.varInt(tool.requiredLevel());
  }

  private static ToolView readTool(FrameReader in) {
    return new ToolView(in.string(ID), in.string(ID), in.string(TEXT), readIcon(in), in.varInt());
  }

  private static KeptView readKept(FrameReader in) {
    return new KeptView(in.string(ID), in.string(ID), in.varInt());
  }

  private static void writeSpend(FrameWriter out, SpendView spend) {
    out.string(spend.skillId(), ID);
    out.string(spend.adaptationId(), ID);
    out.varInt(spend.level());
    out.varInt(spend.knowledge());
    out.varInt(spend.power());
    out.enumValue(spend.source());
  }

  private static SpendView readSpend(FrameReader in) {
    return new SpendView(in.string(ID), in.string(ID), in.varInt(), in.varInt(), in.varInt(), in.enumValue(SpendView.Source.class));
  }

  private static void writeGroupLabels(FrameWriter out, GroupLabelView labels) {
    out.string(labels.skillId(), ID);
    out.list(labels.labels(), FrameLimits.MAX_ROW_GROUPS, (FrameWriter writer, String label) -> writer.string(label, TEXT));
  }

  private static GroupLabelView readGroupLabels(FrameReader in) {
    return new GroupLabelView(in.string(ID), in.list(FrameLimits.MAX_ROW_GROUPS, (FrameReader reader) -> reader.string(TEXT)));
  }

  private static void writeShortName(FrameWriter out, ShortNameView name) {
    out.string(name.adaptationId(), ID);
    out.string(name.name(), TEXT);
  }

  private static ShortNameView readShortName(FrameReader in) {
    return new ShortNameView(in.string(ID), in.string(TEXT));
  }

  private static void writeRecipe(FrameWriter out, RecipeView recipe) {
    out.string(recipe.adaptationId(), ID);
    out.enumValue(recipe.kind());
    out.varInt(recipe.requiredLevel());
    out.string(recipe.group(), ID);
    out.varInt(recipe.width());
    out.list(recipe.inputs(), FrameLimits.MAX_RECIPE_INPUTS, FrameCodec::writeRecipeItem);
    writeRecipeItem(out, recipe.result());
  }

  private static RecipeView readRecipe(FrameReader in) {
    return new RecipeView(in.string(ID), in.enumValue(RecipeView.Kind.class), in.varInt(), in.string(ID), in.varInt(),
        in.list(FrameLimits.MAX_RECIPE_INPUTS, FrameCodec::readRecipeItem), readRecipeItem(in));
  }

  private static void writeRecipeItem(FrameWriter out, RecipeView.Item item) {
    writeRecipeChoice(out, item);
    out.list(item.alternatives(), FrameLimits.MAX_RECIPE_ALTERNATIVES, FrameCodec::writeRecipeChoice);
  }

  private static void writeRecipeChoice(FrameWriter out, RecipeView.Item item) {
    writeIcon(out, item.icon());
    out.string(item.name(), TEXT);
    out.string(item.nameKey(), ID);
    out.varInt(item.count());
    out.list(item.effects(), FrameLimits.MAX_RECIPE_EFFECTS, (FrameWriter writer, RecipeView.Effect effect) -> {
      writer.string(effect.effectId(), ID);
      writer.varInt(effect.amplifier());
      writer.varInt(effect.durationTicks());
      writer.bool(effect.harmful());
    });
  }

  private static RecipeView.Item readRecipeItem(FrameReader in) {
    RecipeView.Item item = readRecipeChoice(in);
    return new RecipeView.Item(item.icon(), item.name(), item.nameKey(), item.count(), item.effects(),
        in.list(FrameLimits.MAX_RECIPE_ALTERNATIVES, FrameCodec::readRecipeChoice));
  }

  private static RecipeView.Item readRecipeChoice(FrameReader in) {
    return new RecipeView.Item(readIcon(in), in.string(TEXT), in.string(ID), in.varInt(), in.list(FrameLimits.MAX_RECIPE_EFFECTS,
        (FrameReader reader) -> new RecipeView.Effect(reader.string(ID), reader.varInt(), reader.varInt(), reader.bool())));
  }

  private static void writeGuide(FrameWriter out, XpGuideView guide) {
    out.string(guide.skillId(), ID);
    out.list(guide.parents(), FrameLimits.MAX_SKILLS, FrameCodec::writeId);
    out.list(guide.sections(), FrameLimits.MAX_ROW_GROUPS, (FrameWriter writer, XpGuideView.Section section) -> {
      writer.string(section.skillId(), ID);
      writer.string(section.title(), TEXT);
      writeLines(writer, section.lines());
    });
  }

  private static XpGuideView readGuide(FrameReader in) {
    return new XpGuideView(in.string(ID), in.list(FrameLimits.MAX_SKILLS, FrameCodec::readId),
        in.list(FrameLimits.MAX_ROW_GROUPS, (FrameReader reader) -> new XpGuideView.Section(reader.string(ID),
            reader.string(TEXT), readLines(reader))));
  }

  private static void writeSkillGuide(FrameWriter out, GuideView guide) {
    out.string(guide.skillId(), ID);
    out.list(guide.entries(), FrameLimits.MAX_GUIDE_PAGES, (FrameWriter writer, GuideView.Entry entry) -> {
      writer.string(entry.id(), ID);
      writer.string(entry.section(), TEXT);
      writeRecipeItem(writer, entry.icon());
      writer.string(entry.title(), TEXT);
      writer.string(entry.adaptationId(), ID);
      writer.varInt(entry.level());
      writer.string(entry.unlock(), TEXT);
      writer.list(entry.blocks(), FrameLimits.MAX_GUIDE_BLOCKS, FrameCodec::writeGuideBlock);
    });
  }

  private static GuideView readSkillGuide(FrameReader in) {
    return new GuideView(in.string(ID), in.list(FrameLimits.MAX_GUIDE_PAGES, (FrameReader reader) -> new GuideView.Entry(
        reader.string(ID), reader.string(TEXT), readRecipeItem(reader), reader.string(TEXT), reader.string(ID), reader.varInt(),
        reader.string(TEXT), reader.list(FrameLimits.MAX_GUIDE_BLOCKS, FrameCodec::readGuideBlock))));
  }

  private static void writeGuideBlock(FrameWriter out, GuideView.Block block) {
    switch (block) {
      case GuideView.Line line -> {
        out.u8(GUIDE_LINE);
        out.string(line.text(), TEXT);
      }
      case GuideView.Recipe recipe -> {
        out.u8(GUIDE_RECIPE);
        writeRecipe(out, recipe.recipe());
      }
      case GuideView.Step step -> {
        out.u8(GUIDE_STEP);
        out.varInt(step.number());
        out.string(step.text(), TEXT);
        out.list(step.items(), FrameLimits.MAX_GUIDE_ITEMS, FrameCodec::writeRecipeItem);
        writeRecipeItem(out, step.result());
      }
      case GuideView.Row row -> {
        out.u8(GUIDE_ROW);
        out.string(row.label(), TEXT);
        out.list(row.items(), FrameLimits.MAX_GUIDE_ITEMS, FrameCodec::writeRecipeItem);
      }
    }
  }

  private static GuideView.Block readGuideBlock(FrameReader in) {
    int kind = in.u8();
    return switch (kind) {
      case GUIDE_LINE -> new GuideView.Line(in.string(TEXT));
      case GUIDE_RECIPE -> new GuideView.Recipe(readRecipe(in));
      case GUIDE_STEP -> new GuideView.Step(in.varInt(), in.string(TEXT), in.list(FrameLimits.MAX_GUIDE_ITEMS, FrameCodec::readRecipeItem),
          readRecipeItem(in));
      case GUIDE_ROW -> new GuideView.Row(in.string(TEXT), in.list(FrameLimits.MAX_GUIDE_ITEMS, FrameCodec::readRecipeItem));
      default -> throw new IllegalArgumentException("unknown guide block " + kind);
    };
  }

  private static void writeCatalog(FrameWriter out, CatalogView catalog) {
    out.varLong(catalog.revision());
    out.string(catalog.locale(), ID);
    out.list(catalog.skills(), FrameLimits.MAX_SKILLS, FrameCodec::writeSkill);
    out.list(catalog.preferences(), FrameLimits.MAX_PREFERENCES, FrameCodec::writePreference);
    if (out.version() >= ClientProtocol.MASTERWORK_VERSION) {
      writeMasterwork(out, catalog.masterwork());
    }
  }

  private static CatalogView readCatalog(FrameReader in) {
    return new CatalogView(in.varLong(), in.string(ID), in.list(FrameLimits.MAX_SKILLS, FrameCodec::readSkill),
        in.list(FrameLimits.MAX_PREFERENCES, FrameCodec::readPreference),
        in.version() >= ClientProtocol.MASTERWORK_VERSION ? readMasterwork(in) : MasterworkView.NONE);
  }

  private static void writeMasterwork(FrameWriter out, MasterworkView masterwork) {
    out.varInt(masterwork.requiredLevel());
    out.varInt(masterwork.bonusLevels());
    if (out.version() >= ClientProtocol.MASTERIES_VERSION) {
      out.varInt(masterwork.masteryCost());
      out.varInt(masterwork.capstoneCost());
    }
    out.list(masterwork.skills(), FrameLimits.MAX_SKILLS, (FrameWriter writer, MasterworkView.Entry entry) -> {
      writer.string(entry.skillId(), ID);
      writer.string(entry.title(), TEXT);
      writer.string(entry.perk(), TEXT);
      if (writer.version() >= ClientProtocol.MASTERWORK_GAINS_VERSION) {
        writer.list(entry.gains(), FrameLimits.MAX_ADAPTATIONS, (FrameWriter gains, MasterworkView.Gain gain) -> {
          gains.string(gain.adaptationId(), ID);
          gains.string(gain.text(), TEXT);
          gains.bool(gain.pastMax());
          if (gains.version() >= ClientProtocol.MASTERWORK_PAGE_VERSION) {
            gains.list(gain.pastMaxLines(), FrameLimits.MAX_LEVELS, FrameCodec::writeLines);
          }
        });
      }
      if (writer.version() >= ClientProtocol.MASTERIES_VERSION) {
        writer.string(entry.capstone(), TEXT);
      }
    });
  }

  private static MasterworkView readMasterwork(FrameReader in) {
    boolean masteries = in.version() >= ClientProtocol.MASTERIES_VERSION;
    return new MasterworkView(in.varInt(), in.varInt(), masteries ? in.varInt() : 0, masteries ? in.varInt() : 0, in.list(FrameLimits.MAX_SKILLS,
        (FrameReader reader) -> new MasterworkView.Entry(reader.string(ID), reader.string(TEXT), reader.string(TEXT),
            reader.version() >= ClientProtocol.MASTERWORK_GAINS_VERSION
                ? reader.list(FrameLimits.MAX_ADAPTATIONS,
                    (FrameReader gains) -> new MasterworkView.Gain(gains.string(ID), gains.string(TEXT), gains.bool(),
                        gains.version() >= ClientProtocol.MASTERWORK_PAGE_VERSION
                            ? gains.list(FrameLimits.MAX_LEVELS, FrameCodec::readLines) : List.of()))
                : List.of(),
            reader.version() >= ClientProtocol.MASTERIES_VERSION ? reader.string(TEXT) : "")));
  }

  private static void writeSkill(FrameWriter out, SkillView skill) {
    out.string(skill.id(), ID);
    out.string(skill.name(), TEXT);
    out.string(skill.description(), TEXT);
    writeIcon(out, skill.icon());
    out.i32(skill.color());
    out.bool(skill.enabled());
    out.list(skill.rowGroups(), FrameLimits.MAX_ROW_GROUPS,
        (FrameWriter writer, List<String> row) -> writer.list(row, FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeId));
    out.list(skill.preferences(), FrameLimits.MAX_PREFERENCES, FrameCodec::writePreference);
    out.list(skill.adaptations(), FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeAdaptation);
    if (out.version() >= ClientProtocol.MASTERIES_VERSION) {
      out.list(skill.masteries(), FrameLimits.MAX_ROW_GROUPS, (FrameWriter writer, MasteryView mastery) -> {
        writer.string(mastery.id(), ID);
        writer.string(mastery.name(), TEXT);
        writeIcon(writer, mastery.icon());
        writer.list(mastery.members(), FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeId);
        writer.string(mastery.perk(), TEXT);
        if (writer.version() >= ClientProtocol.MASTERY_MENU_VERSION) {
          writer.string(mastery.menu(), TEXT);
        }
      });
    } else if (out.version() >= ClientProtocol.MASTERWORK_GROUPS_VERSION) {
      out.varInt(0);
    }
  }

  private static SkillView readSkill(FrameReader in) {
    return new SkillView(
        in.string(ID),
        in.string(TEXT),
        in.string(TEXT),
        readIcon(in),
        in.i32(),
        in.bool(),
        in.list(FrameLimits.MAX_ROW_GROUPS, (FrameReader reader) -> reader.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readId)),
        in.list(FrameLimits.MAX_PREFERENCES, FrameCodec::readPreference),
        in.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readAdaptation),
        readMasteries(in)
    );
  }

  /** A skill's Masteries; none from a server before {@link ClientProtocol#MASTERIES_VERSION}, whose grouped entries are read past. */
  private static List<MasteryView> readMasteries(FrameReader in) {
    if (in.version() >= ClientProtocol.MASTERIES_VERSION) {
      return in.list(FrameLimits.MAX_ROW_GROUPS, (FrameReader reader) -> new MasteryView(reader.string(ID), reader.string(TEXT),
          readIcon(reader), reader.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readId), reader.string(TEXT),
          reader.version() >= ClientProtocol.MASTERY_MENU_VERSION ? reader.string(TEXT) : ""));
    }
    if (in.version() >= ClientProtocol.MASTERWORK_GROUPS_VERSION) {
      in.list(FrameLimits.MAX_ROW_GROUPS, (FrameReader reader) -> {
        readAdaptation(reader);
        reader.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readId);
        return reader.version() >= ClientProtocol.MASTERWORK_PAGE_VERSION ? reader.string(TEXT) : "";
      });
    }
    return List.of();
  }

  private static void writeAdaptation(FrameWriter out, AdaptationView adaptation) {
    out.string(adaptation.id(), ID);
    out.string(adaptation.skillId(), ID);
    out.string(adaptation.name(), TEXT);
    out.string(adaptation.description(), TEXT);
    out.string(adaptation.usage(), TEXT);
    writeIcon(out, adaptation.icon());
    out.bool(adaptation.enabled());
    out.varInt(adaptation.maxLevel());
    out.bool(adaptation.permanent());
    out.list(adaptation.knowledgeCosts(), FrameLimits.MAX_LEVELS, FrameWriter::varInt);
    out.list(adaptation.refunds(), FrameLimits.MAX_LEVELS, FrameWriter::varInt);
    out.list(adaptation.powerCosts(), FrameLimits.MAX_LEVELS, FrameWriter::varInt);
    out.list(adaptation.requirements(), FrameLimits.MAX_REQUIREMENTS, (FrameWriter writer, RequirementView requirement) -> {
      writer.string(requirement.adaptationId(), ID);
      writer.varInt(requirement.level());
    });
    out.list(adaptation.statLines(), FrameLimits.MAX_LEVELS, FrameCodec::writeLines);
    out.list(adaptation.preferences(), FrameLimits.MAX_PREFERENCES, FrameCodec::writePreference);
    out.list(adaptation.preferenceGroups(), FrameLimits.MAX_PREFERENCE_GROUPS, FrameCodec::writePreferenceGroup);
  }

  private static AdaptationView readAdaptation(FrameReader in) {
    return new AdaptationView(
        in.string(ID),
        in.string(ID),
        in.string(TEXT),
        in.string(TEXT),
        in.string(TEXT),
        readIcon(in),
        in.bool(),
        in.varInt(),
        in.bool(),
        in.list(FrameLimits.MAX_LEVELS, FrameReader::varInt),
        in.list(FrameLimits.MAX_LEVELS, FrameReader::varInt),
        in.list(FrameLimits.MAX_LEVELS, FrameReader::varInt),
        in.list(FrameLimits.MAX_REQUIREMENTS, (FrameReader reader) -> new RequirementView(reader.string(ID), reader.varInt())),
        in.list(FrameLimits.MAX_LEVELS, FrameCodec::readLines),
        in.list(FrameLimits.MAX_PREFERENCES, FrameCodec::readPreference),
        in.list(FrameLimits.MAX_PREFERENCE_GROUPS, FrameCodec::readPreferenceGroup)
    );
  }

  private static void writePreference(FrameWriter out, PreferenceView preference) {
    out.string(preference.id(), ID);
    out.string(preference.label(), TEXT);
    out.string(preference.defaultValue(), ID);
    out.list(preference.choices(), FrameLimits.MAX_CHOICES, (FrameWriter writer, PreferenceChoiceView choice) -> {
      writer.string(choice.value(), ID);
      writer.string(choice.label(), TEXT);
      writeIcon(writer, choice.icon());
      writer.varInt(choice.minimumLevel());
    });
    out.bool(preference.playerEditable());
  }

  private static PreferenceView readPreference(FrameReader in) {
    return new PreferenceView(
        in.string(ID),
        in.string(TEXT),
        in.string(ID),
        in.list(FrameLimits.MAX_CHOICES, (FrameReader reader) -> new PreferenceChoiceView(reader.string(ID),
            reader.string(TEXT), readIcon(reader), reader.varInt())),
        in.bool()
    );
  }

  private static void writePreferenceGroup(FrameWriter out, PreferenceGroupView group) {
    out.string(group.id(), ID);
    out.string(group.label(), TEXT);
    writeIcon(out, group.icon());
    out.list(group.entries(), FrameLimits.MAX_GROUP_ENTRIES, (FrameWriter writer, PreferenceGroupView.Entry entry) -> {
      writer.string(entry.preferenceId(), ID);
      writeIcon(writer, entry.icon());
    });
  }

  private static PreferenceGroupView readPreferenceGroup(FrameReader in) {
    return new PreferenceGroupView(in.string(ID), in.string(TEXT), readIcon(in),
        in.list(FrameLimits.MAX_GROUP_ENTRIES, (FrameReader reader) -> new PreferenceGroupView.Entry(reader.string(ID),
            readIcon(reader))));
  }

  private static void writeHeader(FrameWriter out, PlayerHeader header) {
    out.varInt(header.masterLevel());
    out.f64(header.masterProgress());
    out.varInt(header.powerUsed());
    out.varInt(header.powerMax());
    out.i64(header.wisdom());
  }

  private static PlayerHeader readHeader(FrameReader in) {
    return new PlayerHeader(in.varInt(), in.f64(), in.varInt(), in.varInt(), in.i64());
  }

  private static void writeSkillLine(FrameWriter out, SkillLineView line) {
    out.string(line.skillId(), ID);
    out.f64(line.xp());
    out.varInt(line.level());
    out.f64(line.progress());
    out.f64(line.xpToNext());
    out.i64(line.knowledge());
    if (out.version() >= ClientProtocol.MASTERWORK_VERSION) {
      out.enumValue(line.masterwork());
    }
  }

  private static SkillLineView readSkillLine(FrameReader in) {
    return new SkillLineView(in.string(ID), in.f64(), in.varInt(), in.f64(), in.f64(), in.i64(),
        in.version() >= ClientProtocol.MASTERWORK_VERSION ? in.enumValue(MasterworkState.class, MasterworkState.HIDDEN)
            : MasterworkState.HIDDEN);
  }

  private static void writeLevels(FrameWriter out, Map<String, Integer> levels) {
    out.list(List.copyOf(new TreeMap<>(levels).entrySet()), FrameLimits.MAX_PLAYER_ENTRIES,
        (FrameWriter writer, Map.Entry<String, Integer> entry) -> {
          writer.string(entry.getKey(), ID);
          writer.varInt(entry.getValue());
        });
  }

  private static Map<String, Integer> readLevels(FrameReader in) {
    int count = in.varInt();
    if (count > FrameLimits.MAX_PLAYER_ENTRIES) {
      throw new IllegalArgumentException("level map of " + count + " exceeds " + FrameLimits.MAX_PLAYER_ENTRIES);
    }
    Map<String, Integer> levels = new HashMap<>();
    for (int index = 0; index < count; index++) {
      String id = in.string(ID);
      if (levels.put(id, in.varInt()) != null) {
        throw new IllegalArgumentException("duplicate level for " + id);
      }
    }
    return levels;
  }

  private static void writePreferenceKey(FrameWriter out, PreferenceKey key) {
    out.enumValue(key.owner());
    out.string(key.ownerId(), ID);
    out.string(key.preferenceId(), ID);
  }

  private static PreferenceKey readPreferenceKey(FrameReader in) {
    return new PreferenceKey(in.enumValue(PreferenceOwner.class), in.string(ID), in.string(ID));
  }

  private static void writePreferenceValue(FrameWriter out, PreferenceValue value) {
    writePreferenceKey(out, value.key());
    out.string(value.value(), ID);
  }

  private static PreferenceValue readPreferenceValue(FrameReader in) {
    return new PreferenceValue(readPreferenceKey(in), in.string(ID));
  }

  private static void writePlayer(FrameWriter out, PlayerView player) {
    writeHeader(out, player.header());
    out.list(player.skills(), FrameLimits.MAX_SKILLS, FrameCodec::writeSkillLine);
    writeLevels(out, player.adaptationLevels());
    out.list(player.preferences(), FrameLimits.MAX_PLAYER_ENTRIES, FrameCodec::writePreferenceValue);
    writeAccess(out, player.access());
    writeBought(out, player.masteries(), player.capstones());
  }

  private static PlayerView readPlayer(FrameReader in) {
    return new PlayerView(readHeader(in), in.list(FrameLimits.MAX_SKILLS, FrameCodec::readSkillLine), readLevels(in),
        in.list(FrameLimits.MAX_PLAYER_ENTRIES, FrameCodec::readPreferenceValue), readAccess(in),
        readBought(in), readCapstones(in));
  }

  /** The bought Masteries and capstones; a session before {@link ClientProtocol#MASTERIES_VERSION} gets an empty group refund map in their place. */
  private static void writeBought(FrameWriter out, List<String> masteries, List<String> capstones) {
    if (out.version() >= ClientProtocol.MASTERIES_VERSION) {
      out.list(masteries, FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeId);
      out.list(capstones, FrameLimits.MAX_SKILLS, FrameCodec::writeId);
    } else if (out.version() >= ClientProtocol.MASTERWORK_GROUPS_VERSION) {
      out.varInt(0);
    }
  }

  /** The bought Masteries; none from a server before {@link ClientProtocol#MASTERIES_VERSION}, whose group refunds are read past. */
  private static List<String> readBought(FrameReader in) {
    if (in.version() >= ClientProtocol.MASTERIES_VERSION) {
      return in.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readId);
    }
    if (in.version() >= ClientProtocol.MASTERWORK_GROUPS_VERSION) {
      in.list(FrameLimits.MAX_ADAPTATIONS, (FrameReader reader) -> {
        reader.string(ID);
        return reader.list(FrameLimits.MAX_LEVELS, FrameReader::varInt);
      });
    }
    return List.of();
  }

  private static List<String> readCapstones(FrameReader in) {
    return in.version() >= ClientProtocol.MASTERIES_VERSION ? in.list(FrameLimits.MAX_SKILLS, FrameCodec::readId) : List.of();
  }

  private static void writeAccess(FrameWriter out, PlayerAccess access) {
    out.bool(access.debug());
    out.bool(access.refunds());
    out.bool(access.preferences());
    out.list(access.skills(), FrameLimits.MAX_SKILLS, FrameCodec::writeId);
    out.list(List.copyOf(new TreeMap<>(access.adaptationRows()).entrySet()), FrameLimits.MAX_SKILLS,
        (FrameWriter writer, Map.Entry<String, List<List<String>>> entry) -> {
          writer.string(entry.getKey(), ID);
          writer.list(entry.getValue(), FrameLimits.MAX_ADAPTATIONS,
              (FrameWriter rowWriter, List<String> row) -> rowWriter.list(row, FrameLimits.MAX_ADAPTATIONS,
                  FrameCodec::writeId));
        });
  }

  private static PlayerAccess readAccess(FrameReader in) {
    boolean debug = in.bool();
    boolean refunds = in.bool();
    boolean preferences = in.bool();
    List<String> skills = in.list(FrameLimits.MAX_SKILLS, FrameCodec::readId);
    int count = in.varInt();
    if (count > FrameLimits.MAX_SKILLS) {
      throw new IllegalArgumentException("access map of " + count + " exceeds " + FrameLimits.MAX_SKILLS);
    }
    Map<String, List<List<String>>> rows = new HashMap<>();
    for (int index = 0; index < count; index++) {
      String skillId = in.string(ID);
      List<List<String>> skillRows = in.list(FrameLimits.MAX_ADAPTATIONS,
          (FrameReader reader) -> reader.list(FrameLimits.MAX_ADAPTATIONS, FrameCodec::readId));
      if (rows.put(skillId, skillRows) != null) {
        throw new IllegalArgumentException("duplicate access rows for " + skillId);
      }
    }
    return new PlayerAccess(debug, refunds, preferences, skills, rows);
  }

  private static void writeDelta(FrameWriter out, PlayerDelta delta) {
    out.bool(delta.header() != null);
    if (delta.header() != null) {
      writeHeader(out, delta.header());
    }
    out.list(delta.skills(), FrameLimits.MAX_SKILLS, FrameCodec::writeSkillLine);
    writeLevels(out, delta.adaptationLevels());
    out.list(delta.preferences(), FrameLimits.MAX_PLAYER_ENTRIES, FrameCodec::writePreferenceValue);
    out.list(delta.clearedPreferences(), FrameLimits.MAX_PLAYER_ENTRIES, FrameCodec::writePreferenceKey);
    out.bool(delta.access() != null);
    if (delta.access() != null) {
      writeAccess(out, delta.access());
    }
    if (out.version() >= ClientProtocol.MASTERIES_VERSION) {
      out.bool(delta.masteries() != null);
      if (delta.masteries() != null) {
        out.list(delta.masteries(), FrameLimits.MAX_ADAPTATIONS, FrameCodec::writeId);
      }
      out.bool(delta.capstones() != null);
      if (delta.capstones() != null) {
        out.list(delta.capstones(), FrameLimits.MAX_SKILLS, FrameCodec::writeId);
      }
    } else if (out.version() >= ClientProtocol.MASTERWORK_GROUPS_VERSION) {
      out.varInt(0);
    }
  }

  private static PlayerDelta readDelta(FrameReader in) {
    PlayerHeader header = in.bool() ? readHeader(in) : null;
    List<SkillLineView> skills = in.list(FrameLimits.MAX_SKILLS, FrameCodec::readSkillLine);
    Map<String, Integer> levels = readLevels(in);
    List<PreferenceValue> preferences = in.list(FrameLimits.MAX_PLAYER_ENTRIES, FrameCodec::readPreferenceValue);
    List<PreferenceKey> cleared = in.list(FrameLimits.MAX_PLAYER_ENTRIES, FrameCodec::readPreferenceKey);
    PlayerAccess access = in.bool() ? readAccess(in) : null;
    if (in.version() < ClientProtocol.MASTERIES_VERSION) {
      readBought(in);
      return new PlayerDelta(header, skills, levels, preferences, cleared, access, null, null);
    }
    return new PlayerDelta(header, skills, levels, preferences, cleared, access, in.bool() ? readBought(in) : null,
        in.bool() ? readCapstones(in) : null);
  }

  private static void writePanel(FrameWriter out, PanelView panel) {
    out.varInt(panel.sessionId());
    out.varInt(panel.revision());
    out.string(panel.title(), TEXT);
    out.u8(panel.rows());
    out.enumValue(panel.layout());
    out.bool(panel.paging() != null);
    if (panel.paging() != null) {
      out.varInt(panel.paging().page());
      out.varInt(panel.paging().pages());
      out.varInt(panel.paging().total());
    }
    out.list(panel.breadcrumb(), FrameLimits.MAX_BREADCRUMB, FrameCodec::writeText);
    out.list(panel.tiles(), FrameLimits.MAX_TILES, FrameCodec::writeTile);
    if (panel.dress() != null) {
      out.string(panel.dress().theme(), ID);
      out.list(List.copyOf(panel.dress().progress().entrySet()), FrameLimits.MAX_TILES,
          (FrameWriter writer, Map.Entry<Integer, Double> bar) -> {
            writer.varInt(bar.getKey());
            writer.varInt((int) Math.round(bar.getValue() * PROGRESS_STEPS));
          });
    }
  }

  private static PanelDress readDress(FrameReader in) {
    String theme = in.string(ID);
    Map<Integer, Double> progress = new TreeMap<>();
    for (int[] bar : in.list(FrameLimits.MAX_TILES, (FrameReader reader) -> new int[] {reader.varInt(), reader.varInt()})) {
      progress.put(bar[0], Math.min(PROGRESS_STEPS, Math.max(0, bar[1])) / (double) PROGRESS_STEPS);
    }
    return new PanelDress(theme, progress);
  }

  private static PanelView readPanel(FrameReader in) {
    int sessionId = in.varInt();
    int revision = in.varInt();
    String title = in.string(TEXT);
    int rows = in.u8();
    PanelLayout layout = in.enumValue(PanelLayout.class, PanelLayout.GRID);
    PanelPaging paging = in.bool() ? new PanelPaging(in.varInt(), in.varInt(), in.varInt()) : null;
    List<String> breadcrumb = in.list(FrameLimits.MAX_BREADCRUMB, FrameCodec::readText);
    return new PanelView(sessionId, revision, title, rows, layout, paging, breadcrumb,
        in.list(FrameLimits.MAX_TILES, FrameCodec::readTile));
  }

  private static void writeSkin(FrameWriter out, SkinView view) {
    MenuSkin skin = view.skin();
    out.varInt(view.skinId());
    out.u8(view.rows());
    out.string(skin.id(), ID);
    out.string(skin.kit(), ID);
    out.list(skin.panels(), FrameLimits.MAX_SKIN_PARTS, (FrameWriter writer, MenuSkin.Panel panel) -> {
      writeArea(writer, panel.column(), panel.row(), panel.width(), panel.height());
      writer.string(panel.heading(), TEXT);
      writer.enumValue(panel.tone());
    });
    out.list(skin.labels(), FrameLimits.MAX_SKIN_PARTS, (FrameWriter writer, MenuSkin.Label label) -> {
      writeArea(writer, label.column(), label.row(), label.width(), 1);
      writer.string(label.text(), TEXT);
      writer.enumValue(label.tone());
      writer.enumValue(label.align());
    });
    out.list(List.copyOf(skin.cells().entrySet()), FrameLimits.MAX_TILES,
        (FrameWriter writer, Map.Entry<Integer, MenuSkin.Cell> entry) -> {
          writer.u8(entry.getKey());
          writer.enumValue(entry.getValue().role());
          writer.enumValue(entry.getValue().tone());
          writer.string(entry.getValue().ghost(), ID);
        });
    out.list(view.fields(), FrameLimits.MAX_SKIN_PARTS, (FrameWriter writer, SkinView.SkinField field) -> {
      writeArea(writer, field.field().column(), field.field().row(), field.field().width(), 1);
      writer.string(field.value(), FrameLimits.MAX_INPUT_BYTES);
    });
    if (out.version() >= ClientProtocol.SKIN_NOTE_VERSION) {
      out.string(skin.note(), TEXT);
    }
    if (out.version() >= ClientProtocol.SKIN_DATA_VERSION) {
      out.list(List.copyOf(skin.data().entrySet()), MenuSkin.MAX_DATA, (FrameWriter writer, Map.Entry<String, String> entry) -> {
        writer.string(entry.getKey(), ID);
        writer.string(entry.getValue(), TEXT);
      });
    }
  }

  private static SkinView readSkin(FrameReader in) {
    int skinId = in.varInt();
    int rows = in.u8();
    MenuSkin.Builder skin = MenuSkin.builder(in.string(ID), in.string(ID));
    in.list(FrameLimits.MAX_SKIN_PARTS, (FrameReader reader) -> skin.panel(new MenuSkin.Panel(reader.u8(), reader.u8(),
        reader.u8(), reader.u8(), reader.string(TEXT), reader.enumValue(MenuSkin.Tone.class, MenuSkin.Tone.PLAIN))));
    in.list(FrameLimits.MAX_SKIN_PARTS, (FrameReader reader) -> {
      int column = reader.u8();
      int row = reader.u8();
      int width = reader.u8();
      reader.u8();
      return skin.label(column, row, width, reader.string(TEXT), reader.enumValue(MenuSkin.Tone.class, MenuSkin.Tone.PLAIN),
          reader.enumValue(MenuSkin.Align.class, MenuSkin.Align.LEFT));
    });
    in.list(FrameLimits.MAX_TILES, (FrameReader reader) -> skin.cell(reader.u8(), new MenuSkin.Cell(
        reader.enumValue(MenuSkin.Role.class, MenuSkin.Role.SHOW), reader.enumValue(MenuSkin.Tone.class, MenuSkin.Tone.PLAIN),
        reader.string(ID))));
    List<SkinView.SkinField> fields = in.list(FrameLimits.MAX_SKIN_PARTS, (FrameReader reader) -> {
      int column = reader.u8();
      int row = reader.u8();
      int width = reader.u8();
      reader.u8();
      MenuSkin.Field field = new MenuSkin.Field(column, row, width);
      skin.field(column, row, width);
      return new SkinView.SkinField(field, reader.string(FrameLimits.MAX_INPUT_BYTES));
    });
    if (in.version() >= ClientProtocol.SKIN_NOTE_VERSION) {
      skin.note(in.string(TEXT));
    }
    if (in.version() >= ClientProtocol.SKIN_DATA_VERSION) {
      in.list(MenuSkin.MAX_DATA, (FrameReader reader) -> skin.data(reader.string(ID), reader.string(TEXT)));
    }
    return new SkinView(skinId, rows, skin.build(), fields);
  }

  private static void writeArea(FrameWriter out, int column, int row, int width, int height) {
    out.u8(column);
    out.u8(row);
    out.u8(width);
    out.u8(height);
  }

  private static void writeTile(FrameWriter out, PanelTile tile) {
    out.varInt(tile.slot());
    writeIcon(out, tile.icon());
    out.varInt(tile.amount());
    out.string(tile.name(), TEXT);
    writeLines(out, tile.lore());
    out.bool(tile.glint());
    out.bool(tile.hint() != null);
    if (tile.hint() != null) {
      writeHint(out, tile.hint());
    }
    out.enumValue(tile.role());
    out.string(tile.section(), TEXT);
    out.string(tile.value(), TEXT);
    out.bool(tile.description() != null);
    if (tile.description() != null) {
      writeLines(out, tile.description());
    }
    out.list(tile.actions(), FrameLimits.MAX_TILE_ACTIONS, (FrameWriter writer, TileAction action) -> {
      writer.enumValue(action.click());
      writer.string(action.label(), TEXT);
    });
  }

  private static PanelTile readTile(FrameReader in) {
    int slot = in.varInt();
    IconRef icon = readIcon(in);
    int amount = in.varInt();
    String name = in.string(TEXT);
    List<String> lore = readLines(in);
    boolean glint = in.bool();
    TileHint hint = in.bool() ? readHint(in) : null;
    TileRole role = in.enumValue(TileRole.class, TileRole.INFO);
    String section = in.string(TEXT);
    String value = in.string(TEXT);
    List<String> description = in.bool() ? readLines(in) : null;
    List<TileAction> actions = in.list(FrameLimits.MAX_TILE_ACTIONS,
        (FrameReader reader) -> new TileAction(reader.enumValue(ClickKind.class), reader.string(TEXT)));
    return new PanelTile(slot, icon, amount, name, lore, glint, hint, role, section, value, description, actions);
  }

  private static void writeHint(FrameWriter out, TileHint hint) {
    out.enumValue(hint.kind());
    out.string(hint.value(), TEXT);
    out.bool(hint.typed());
    out.list(hint.options(), FrameLimits.MAX_CHOICES, FrameCodec::writeText);
    writeOptionalNumber(out, hint.min());
    writeOptionalNumber(out, hint.max());
    writeOptionalNumber(out, hint.step());
  }

  private static TileHint readHint(FrameReader in) {
    HintKind kind = in.enumValue(HintKind.class);
    String value = in.string(TEXT);
    boolean typed = in.bool();
    List<String> options = in.list(FrameLimits.MAX_CHOICES, FrameCodec::readText);
    return new TileHint(kind, value, typed, options, readOptionalNumber(in), readOptionalNumber(in), readOptionalNumber(in));
  }

  private static void writeOptionalNumber(FrameWriter out, Double value) {
    out.bool(value != null);
    if (value != null) {
      out.f64(value);
    }
  }

  private static Double readOptionalNumber(FrameReader in) {
    return in.bool() ? in.f64() : null;
  }

  private static void writeItem(FrameWriter out, ItemDescriptor item) {
    out.string(item.id(), ID);
    out.string(item.baseItemId(), ID);
    out.string(item.name(), TEXT);
    writeLines(out, item.lore());
    out.optionalString(item.itemModelId(), ID);
    out.i32(item.customModelData());
    out.bytes(item.components(), FrameLimits.MAX_ITEM_PAYLOAD_BYTES);
  }

  private static ItemDescriptor readItem(FrameReader in) {
    return new ItemDescriptor(in.string(ID), in.string(ID), in.string(TEXT), readLines(in), in.optionalString(ID),
        in.i32(), in.bytes(FrameLimits.MAX_ITEM_PAYLOAD_BYTES));
  }

  private static void writeInsight(FrameWriter out, ServerFrame.InsightTarget target) {
    out.i32(target.entityId());
    out.string(target.typeId(), ID);
    out.string(target.name(), TEXT);
    out.enumValue(target.kind());
    out.f64(target.health());
    out.f64(target.maxHealth());
    out.f64(target.absorption());
    out.f64(target.armor());
    out.enumValue(target.bond());
    out.string(target.ownerName(), ID);
    out.list(target.tags(), FrameLimits.MAX_INSIGHT_TAGS, FrameCodec::writeId);
    out.list(target.stats(), FrameLimits.MAX_INSIGHT_STATS, (FrameWriter writer, ServerFrame.InsightTarget.Stat stat) -> {
      writer.string(stat.attribute(), ID);
      writer.f64(stat.value());
    });
    out.list(target.effects(), FrameLimits.MAX_INSIGHT_EFFECTS,
        (FrameWriter writer, ServerFrame.InsightTarget.Effect effect) -> {
          writer.string(effect.effectId(), ID);
          writer.varInt(effect.amplifier());
          writer.i32(effect.durationTicks());
          writer.bool(effect.harmful());
        });
  }

  private static ServerFrame.InsightTarget readInsight(FrameReader in) {
    return new ServerFrame.InsightTarget(in.i32(), in.string(ID), in.string(TEXT),
        in.enumValue(InsightKind.class, InsightKind.PASSIVE), in.f64(), in.f64(), in.f64(), in.f64(),
        in.enumValue(InsightBond.class, InsightBond.NONE), in.string(ID),
        in.list(FrameLimits.MAX_INSIGHT_TAGS, FrameCodec::readId),
        in.list(FrameLimits.MAX_INSIGHT_STATS,
            (FrameReader reader) -> new ServerFrame.InsightTarget.Stat(reader.string(ID), reader.f64())),
        in.list(FrameLimits.MAX_INSIGHT_EFFECTS, (FrameReader reader) -> new ServerFrame.InsightTarget.Effect(
            reader.string(ID), reader.varInt(), reader.i32(), reader.bool())));
  }

  private static void writeMark(FrameWriter out, ServerFrame.InsightMarks.Mark mark) {
    out.i32(mark.entityId());
    out.enumValue(mark.kind());
    out.f64(mark.health());
  }

  private static ServerFrame.InsightMarks.Mark readMark(FrameReader in) {
    return new ServerFrame.InsightMarks.Mark(in.i32(), in.enumValue(InsightKind.class, InsightKind.PASSIVE), in.f64());
  }
}
