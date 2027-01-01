# scan

`scan` reads the Java source of an app and writes `map.json`: the app's types, the links between them, and everything it could not follow. It reads source only. The app does not need to build, and no library jars are needed.

```
java -jar target/replatform.jar scan <folder> [--out map.json] [--app name]
```

| Option | Default | Meaning |
|---|---|---|
| `<folder>` | | Root of the app's source, for example a cloned repository |
| `-o`, `--out` | `map.json` | Where to write the map |
| `--app` | folder name | App name recorded in the map |

Every `.java` file under the folder is read, except files under `src/test` and build or tool folders (`target`, `build`, `out`, `bin`, `.git`, `.idea` and similar).

Example, on JPetStore:

```
$ java -jar target/replatform.jar scan testbed/apps/jpetstore-6
25 types in 5 packages, 97 links, 0 unresolved. Wrote map.json
```

Every file is kept in memory during a scan. Apache OFBiz (1,094 types, about 360,000 lines) takes about 10 seconds on an idle laptop and a 1.5 GB Java heap. Java's default heap is a quarter of the machine's memory; if a scan runs out of memory, give it more: `java -Xmx2g -jar target/replatform.jar scan ...`

## Output

The fields of `map.json` are described in [architecture.md](architecture.md#mapjson). Lists are sorted, so two scans of the same code give the same file apart from `scannedAt`.

A node is one top-level type. Nested types count as part of the type they are declared in: a link to `Outer.Inner` is a link to `Outer`.

`role` is set when the type declares one: Spring (`@Service`, `@Controller`, `@Repository`, `@Component`, `@Configuration`, Spring Data repository interfaces), JPA (`@Entity`, `@Embeddable`, `@MappedSuperclass`, only when imported from `javax.persistence` or `jakarta.persistence`), MyBatis `@Mapper`, JAX-RS `@Path`, CDI `@Named`, servlets, and EJBs. Otherwise it is left out.

## Links

A link goes from one app type to another. Types from the JDK and libraries are not linked. Each link has a kind and a count of the places in the source that make it.

| Kind | Made by |
|---|---|
| `calls` | A method call, constructor call (`new`), method reference (`Foo::bar`) or field read on the other type |
| `extends` | A class extending a class, or an interface extending an interface |
| `implements` | A class, enum or record implementing an interface |
| `uses-type` | The type's name written anywhere: field, parameter, return type, local variable, cast, type argument, annotation |
| `injects` | A field, constructor or method marked `@Autowired`, `@Inject`, `@Resource` or `@EJB`; or the single constructor of a Spring-managed type |

A call counts toward the type of the object it is made on, which is often a type never named in the calling class. In

```java
order.getLineItems().forEach(lineItem -> lineItem.getItemId());
```

`getLineItems()` returns `List<LineItem>`, so `lineItem` is a `LineItem`, and the class gets a `calls` link to `LineItem`.

## How names are resolved

JavaParser turns each file into a syntax tree. Which type a name refers to is worked out by the scanner itself ([decision 0002](decisions/0002-own-name-resolution.md)), in the order the compiler uses:

1. Type parameters in scope (`T` in `class Box<T>`).
2. The enclosing types and their member types, including member types inherited from app supertypes.
3. Other types in the same file.
4. Single-type imports.
5. Types in the same package.
6. Wildcard imports (`import a.b.*`).
7. `java.lang`.

A name that matches an app type becomes a link. A name that matches an import or `java.lang` is a library type and is skipped. Anything else is reported.

The type of an expression comes from declarations in the source: local variables (including `var`), parameters, fields, method return types of app types, and lambda parameters. For common library types the element type is followed through, so `list.get(0)`, `list.stream().filter(...)`, `optional.orElse(...)`, `map.get(key)` and `iterator.next()` keep the type of the elements.

## Unresolved

Nothing is dropped silently. Each entry names the type (or file) where it was found, the symbol as written, and a reason.

| Reason | Meaning |
|---|---|
| `parse-error` | The file did not parse; its types are missing from the map |
| `duplicate-type` | A second file declares a type already seen; it is skipped |
| `unknown-type` | A type name that matches no app type, import or `java.lang` type |
| `wildcard-import` | A type name that may come from a library wildcard import; not checked |
| `unknown-receiver` | A call on something whose type could not be worked out, so its target is unknown |
| `unknown-method` | A call with no receiver that matches no method of the type, its outer types, its app supertypes or its static imports |
| `reflection` | `Class.forName`, `Method.invoke` and similar: the target is chosen at run time. Reported for calls on `Class`, `Method`, `Constructor`, `Field` and `Proxy`, and by method name alone when the type of the object is not known |

## Limits

- Wiring that lives outside Java is not seen: Spring XML, `web.xml`, JNDI lookups, MyBatis mapper XML. Java EE apps such as DayTrader rely on these.
- Type parameters of app types are not followed: a method of `Repo<T>` that returns `T` is treated as returning a library type.
- A lambda passed to an app method, or to a library method not listed above, has parameters of unknown type; calls on them are reported as `unknown-receiver`.
- Overloaded methods are matched by name and number of arguments only, so a call can take the return type of the wrong overload.
- A field inherited from a library class is not known; calls on it are reported as `unknown-receiver`.
- Database tables are not found yet; `tables` is not written.
