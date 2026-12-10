package art.arcane.adapt.engine.gui;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A list, set, array or map setting as the config editor sees it: its entries in order and edits that each return the
 * whole new value to save. Elements and map values are editable when they are a single text, number, switch or choice;
 * other entries can only be removed.
 */
final class ConfigCollection {
  private final Kind kind;
  private final Class<?> fieldType;
  private final Class<?> keyType;
  private final Class<?> elementType;
  private final List<Entry> entries;

  private ConfigCollection(Kind kind, Class<?> fieldType, Class<?> keyType, Class<?> elementType, List<Entry> entries) {
    this.kind = kind;
    this.fieldType = fieldType;
    this.keyType = keyType;
    this.elementType = elementType;
    this.entries = List.copyOf(entries);
  }

  /** The collection held in {@code field} with value {@code value}, or null when the field is not a list, set, array or map. */
  static ConfigCollection of(Field field, Object value) {
    Class<?> type = field.getType();
    if (Map.class.isAssignableFrom(type)) {
      List<Entry> entries = new ArrayList<>();
      if (value instanceof Map<?, ?> map) {
        for (Map.Entry<?, ?> entry : map.entrySet()) {
          entries.add(new Entry(entry.getKey(), entry.getValue()));
        }
      }
      return new ConfigCollection(Kind.MAP, type, argument(field, 0), argument(field, 1), entries);
    }
    if (type.isArray()) {
      List<Entry> entries = new ArrayList<>();
      int length = value == null ? 0 : Array.getLength(value);
      for (int index = 0; index < length; index++) {
        entries.add(new Entry(null, Array.get(value, index)));
      }
      return new ConfigCollection(Kind.ARRAY, type, null, ConfigGuiValueCodec.normalizeType(type.getComponentType()), entries);
    }
    if (Collection.class.isAssignableFrom(type)) {
      List<Entry> entries = new ArrayList<>();
      if (value instanceof Collection<?> collection) {
        for (Object element : collection) {
          entries.add(new Entry(null, element));
        }
      }
      return new ConfigCollection(Set.class.isAssignableFrom(type) ? Kind.SET : Kind.LIST, type, null, argument(field, 0), entries);
    }
    return null;
  }

  boolean map() {
    return kind == Kind.MAP;
  }

  List<Entry> entries() {
    return entries;
  }

  Class<?> elementType() {
    return elementType;
  }

  Class<?> keyType() {
    return keyType;
  }

  /** Whether entries take typed values. */
  boolean editable() {
    return scalar(elementType);
  }

  /** Whether new entries can be added: typed elements, or for a map a typed key and a value with a default. */
  boolean addable() {
    return kind == Kind.MAP ? scalar(keyType) && defaultValue(elementType) != null : editable();
  }

  /** The value with {@code element} appended, or for a map with {@code element} as a new key holding the default value. */
  Object added(Object element) {
    List<Entry> next = new ArrayList<>(entries);
    if (kind == Kind.MAP) {
      for (Entry entry : entries) {
        if (Objects.equals(entry.key(), element)) {
          return build(entries);
        }
      }
      next.add(new Entry(element, defaultValue(elementType)));
    } else {
      next.add(new Entry(null, element));
    }
    return build(next);
  }

  /** The value with entry {@code index} holding {@code value}. */
  Object replaced(int index, Object value) {
    List<Entry> next = new ArrayList<>(entries);
    next.set(index, new Entry(entries.get(index).key(), value));
    return build(next);
  }

  /** The value without entry {@code index}. */
  Object removed(int index) {
    List<Entry> next = new ArrayList<>(entries);
    next.remove(index);
    return build(next);
  }

  private Object build(List<Entry> next) {
    if (kind == Kind.ARRAY) {
      Object array = Array.newInstance(fieldType.getComponentType(), next.size());
      for (int index = 0; index < next.size(); index++) {
        Array.set(array, index, next.get(index).value());
      }
      return array;
    }
    if (kind == Kind.MAP) {
      Map<Object, Object> map = fresh(LinkedHashMap.class);
      for (Entry entry : next) {
        map.put(entry.key(), entry.value());
      }
      return map;
    }
    Collection<Object> collection = fresh(kind == Kind.SET ? LinkedHashSet.class : ArrayList.class);
    for (Entry entry : next) {
      collection.add(entry.value());
    }
    return collection;
  }

  /** An empty instance of the field's own class when it is concrete, else of {@code fallback}. */
  @SuppressWarnings("unchecked")
  private <T> T fresh(Class<?> fallback) {
    Class<?> target = fieldType.isInterface() || Modifier.isAbstract(fieldType.getModifiers()) ? fallback : fieldType;
    try {
      return (T) target.getDeclaredConstructor().newInstance();
    } catch (ReflectiveOperationException | RuntimeException failure) {
      try {
        return (T) fallback.getDeclaredConstructor().newInstance();
      } catch (ReflectiveOperationException impossible) {
        throw new IllegalStateException(impossible);
      }
    }
  }

  /** Whether {@code type} is a value typed as one piece of text. */
  static boolean scalar(Class<?> type) {
    Class<?> normalized = ConfigGuiValueCodec.normalizeType(type);
    return normalized != null && (normalized == String.class || normalized == Character.class || normalized == Boolean.class
        || normalized.isEnum() || ConfigGuiValueCodec.isNumericType(normalized));
  }

  /** The value a new map entry starts with, or null when the type has none. */
  static Object defaultValue(Class<?> type) {
    Class<?> normalized = ConfigGuiValueCodec.normalizeType(type);
    if (normalized == null) {
      return null;
    }
    if (normalized == String.class) {
      return "";
    }
    if (normalized == Boolean.class) {
      return false;
    }
    if (normalized.isEnum()) {
      Object[] constants = normalized.getEnumConstants();
      return constants.length == 0 ? null : constants[0];
    }
    if (ConfigGuiValueCodec.isNumericType(normalized)) {
      return ConfigGuiValueCodec.coerceValue(0, normalized);
    }
    return null;
  }

  private static Class<?> argument(Field field, int index) {
    Type generic = field.getGenericType();
    if (generic instanceof ParameterizedType parameterized && parameterized.getActualTypeArguments().length > index) {
      Type argument = parameterized.getActualTypeArguments()[index];
      if (argument instanceof Class<?> type) {
        return type;
      }
      if (argument instanceof ParameterizedType nested && nested.getRawType() instanceof Class<?> raw) {
        return raw;
      }
    }
    return Object.class;
  }

  /** One entry: its key for a map, else null, and its value. */
  record Entry(Object key, Object value) {
  }

  private enum Kind {
    LIST,
    SET,
    ARRAY,
    MAP
  }
}
