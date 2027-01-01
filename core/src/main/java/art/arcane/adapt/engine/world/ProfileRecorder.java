package art.arcane.adapt.engine.world;

import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Takes what Gson writes as a list of events and leaves the text for later. An event holds only strings and primitive
 * numbers, so the recorded document stays as it was while the objects it came from keep changing.
 */
class ProfileRecorder extends JsonWriter {
  private static final int CHARACTERS_PER_EVENT = 8;
  private static final byte BEGIN_OBJECT = 0;
  private static final byte END_OBJECT = 1;
  private static final byte BEGIN_ARRAY = 2;
  private static final byte END_ARRAY = 3;
  private static final byte NAME = 4;
  private static final byte TEXT = 5;
  private static final byte RAW = 6;
  private static final byte LONG = 7;
  private static final byte DOUBLE = 8;
  private static final byte FLOAT = 9;
  private static final byte TRUE = 10;
  private static final byte FALSE = 11;
  private static final byte NULL = 12;

  private byte[] events;
  private String[] texts;
  private long[] numbers;
  private boolean[] objectScopes = new boolean[32];
  private int eventCount;
  private int textCount;
  private int numberCount;
  private int depth;
  private boolean named;

  /** Room for a document a little larger than {@code expected}; a larger one still fits. */
  ProfileRecorder(Size expected) {
    super(new UnusedWriter());
    events = new byte[withRoom(expected.events())];
    texts = new String[withRoom(expected.texts())];
    numbers = new long[withRoom(expected.numbers())];
  }

  private static int withRoom(int expected) {
    return expected + (expected >> 4) + 64;
  }

  Size size() {
    return new Size(eventCount, textCount, numberCount);
  }

  /** An encoder for the recorded document, free of this recorder; record nothing more after this. */
  Supplier<String> finish(String indent) {
    if (depth != 0 || eventCount == 0) {
      throw new IllegalStateException("The recorded document is incomplete");
    }
    Recording recording = new Recording(events, texts, numbers, eventCount);
    return () -> recording.write(indent);
  }

  @Override
  public JsonWriter beginObject() throws IOException {
    return open(BEGIN_OBJECT, true);
  }

  @Override
  public JsonWriter endObject() throws IOException {
    return close(END_OBJECT, true);
  }

  @Override
  public JsonWriter beginArray() throws IOException {
    return open(BEGIN_ARRAY, false);
  }

  @Override
  public JsonWriter endArray() throws IOException {
    return close(END_ARRAY, false);
  }

  @Override
  public JsonWriter name(String name) throws IOException {
    Objects.requireNonNull(name);
    if (named || depth == 0 || !objectScopes[depth - 1]) {
      throw new IllegalStateException("A name needs an open object");
    }
    named = true;
    return text(NAME, name);
  }

  @Override
  public JsonWriter value(String value) throws IOException {
    if (value == null) {
      return nullValue();
    }
    beforeValue();
    return text(TEXT, value);
  }

  @Override
  public JsonWriter jsonValue(String value) throws IOException {
    if (value == null) {
      return nullValue();
    }
    beforeValue();
    return text(RAW, value);
  }

  @Override
  public JsonWriter nullValue() throws IOException {
    if (named && !getSerializeNulls()) {
      named = false;
      eventCount--;
      texts[--textCount] = null;
      return this;
    }
    beforeValue();
    return event(NULL);
  }

  @Override
  public JsonWriter value(boolean value) throws IOException {
    beforeValue();
    return event(value ? TRUE : FALSE);
  }

  @Override
  public JsonWriter value(Boolean value) throws IOException {
    return value == null ? nullValue() : value(value.booleanValue());
  }

  @Override
  public JsonWriter value(float value) throws IOException {
    beforeValue();
    return number(FLOAT, Float.floatToRawIntBits(value));
  }

  @Override
  public JsonWriter value(double value) throws IOException {
    beforeValue();
    return number(DOUBLE, Double.doubleToRawLongBits(value));
  }

  @Override
  public JsonWriter value(long value) throws IOException {
    beforeValue();
    return number(LONG, value);
  }

  @Override
  public JsonWriter value(Number value) throws IOException {
    return switch (value) {
      case null -> nullValue();
      case Double number -> value(number.doubleValue());
      case Float number -> value(number.floatValue());
      case Long number -> value(number.longValue());
      case Integer number -> value(number.longValue());
      case Short number -> value(number.longValue());
      case Byte number -> value(number.longValue());
      default -> jsonValue(numberText(value));
    };
  }

  /** Other number types can be mutable or malformed, so Gson checks and prints them now. */
  private static String numberText(Number value) throws IOException {
    StringWriter output = new StringWriter();
    JsonWriter writer = new JsonWriter(output);
    writer.setLenient(true);
    writer.value(value);
    return output.toString();
  }

  @Override
  public void flush() {
  }

  @Override
  public void close() {
  }

  private JsonWriter open(byte event, boolean object) {
    beforeValue();
    if (depth == objectScopes.length) {
      objectScopes = Arrays.copyOf(objectScopes, depth * 2);
    }
    objectScopes[depth++] = object;
    return event(event);
  }

  private JsonWriter close(byte event, boolean object) {
    if (named || depth == 0 || objectScopes[depth - 1] != object) {
      throw new IllegalStateException("Nesting problem");
    }
    depth--;
    return event(event);
  }

  private void beforeValue() {
    if (depth == 0 ? eventCount > 0 : objectScopes[depth - 1] != named) {
      throw new IllegalStateException("Nesting problem");
    }
    named = false;
  }

  private JsonWriter event(byte event) {
    if (eventCount == events.length) {
      events = Arrays.copyOf(events, eventCount * 2);
    }
    events[eventCount++] = event;
    return this;
  }

  private JsonWriter text(byte event, String text) {
    if (textCount == texts.length) {
      texts = Arrays.copyOf(texts, textCount * 2);
    }
    texts[textCount++] = text;
    return event(event);
  }

  private JsonWriter number(byte event, long bits) {
    if (numberCount == numbers.length) {
      numbers = Arrays.copyOf(numbers, numberCount * 2);
    }
    numbers[numberCount++] = bits;
    return event(event);
  }

  /** How much a document took, so the next capture of the same profile allocates its arrays once. */
  record Size(int events, int texts, int numbers) {
    static final Size UNKNOWN = new Size(1024, 1024, 512);
  }

  private record Recording(byte[] events, String[] texts, long[] numbers, int eventCount) {
    private String write(String indent) {
      StringWriter output = new StringWriter(eventCount * CHARACTERS_PER_EVENT);
      JsonWriter writer = new JsonWriter(output);
      writer.setLenient(true);
      writer.setHtmlSafe(false);
      writer.setSerializeNulls(true);
      writer.setIndent(indent);
      int text = 0;
      int number = 0;
      try {
        for (int index = 0; index < eventCount; index++) {
          switch (events[index]) {
            case BEGIN_OBJECT -> writer.beginObject();
            case END_OBJECT -> writer.endObject();
            case BEGIN_ARRAY -> writer.beginArray();
            case END_ARRAY -> writer.endArray();
            case NAME -> writer.name(texts[text++]);
            case TEXT -> writer.value(texts[text++]);
            case RAW -> writer.jsonValue(texts[text++]);
            case LONG -> writer.value(numbers[number++]);
            case DOUBLE -> writer.value(Double.longBitsToDouble(numbers[number++]));
            case FLOAT -> writer.value(Float.intBitsToFloat((int) numbers[number++]));
            case TRUE -> writer.value(true);
            case FALSE -> writer.value(false);
            case NULL -> writer.nullValue();
            default -> throw new IllegalStateException("Unknown event " + events[index]);
          }
        }
      } catch (IOException impossible) {
        throw new UncheckedIOException(impossible);
      }
      return output.toString();
    }
  }

  /** Reached only by a Gson method this class does not record. It throws, or the save would lack that value. */
  private static final class UnusedWriter extends Writer {
    @Override
    public void write(char[] characters, int offset, int length) {
      throw new IllegalStateException("Gson wrote text past the recorder");
    }

    @Override
    public void flush() {
    }

    @Override
    public void close() {
    }
  }
}
