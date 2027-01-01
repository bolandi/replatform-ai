# Map results

How well `scan` finds the links between an app's classes. Results are compared with jdeps, the class dependency tool that ships with the JDK, and with answer keys checked by hand. The numbers come from [eval/results/](../eval/results/scores.md); [eval/README.md](../eval/README.md) shows how to rerun them.

## Scores

| App | Answer key | Tool | Precision | Recall | Missed | Extra |
|---|---|---|---|---|---|---|
| JPetStore 6 | 25 classes, 50 links | scan | 1.000 | 1.000 | 0 | 0 |
| | | jdeps 21.0.6 | 1.000 | 1.000 | 0 | 0 |
| Spring PetClinic | 25 classes, 40 links | scan | 1.000 | 1.000 | 0 | 0 |
| | | jdeps 21.0.6 | 0.975 | 0.975 | 1 | 1 |

- **Precision:** of the links a tool found, the share that are in the answer key.
- **Recall:** of the links in the answer key, the share the tool found.

A link is a pair of app classes, where the first uses the second. The answer keys count a link when the other class's name is written in the class, or when the class calls a method on an object of that class. A value that is only passed on, compared or ignored does not count. See [eval/README.md](../eval/README.md#link-files) for the format.

## Where the tools differ

On JPetStore both tools find the same 50 links. On PetClinic they differ on two links, and both were checked again in the source:

| Link | Source | scan | jdeps | Answer key |
|---|---|---|---|---|
| PetClinicApplication -> PetClinicRuntimeHints | `@ImportRuntimeHints(PetClinicRuntimeHints.class)` | found | missed | link |
| PetValidator -> PetType | `pet.getType() == null` | not found | found | no link |

- jdeps does not read annotation values, so it misses classes that are named only there. Spring loads PetClinicRuntimeHints because of this annotation, so the link stays.
- jdeps sees the return type of every compiled method call. `getType()` returns PetType, but PetValidator never names PetType and only checks the value for null, so it is not a link under the key's rule.

## Apps without an answer key

DayTrader 8 and Plants by WebSphere have no answer key, so they are not scored. Both tools find the same classes in each app, and most of the same links:

| App | Classes | scan | jdeps | Both | Only scan | Only jdeps |
|---|---|---|---|---|---|---|
| DayTrader 8 | 141 | 351 | 352 | 346 | 5 | 6 |
| Plants by WebSphere | 36 | 97 | 102 | 97 | 0 | 5 |

All 16 differences were checked in the source. They have three causes, the two above and one more:

| Cause | Found by | Links |
|---|---|---|
| A class named only in an annotation value | scan | 4 |
| A class named only as a type argument of a local variable, which jdeps does not see | scan | 1 |
| A method's return type, when the class ignores the result or only passes it on | jdeps | 11 |

- Annotation values: in DayTrader, MarketSummaryWebSocket -> ActionDecoder and QuotePriceChangeListEncoder, and PingWebSocketJson -> JsonDecoder and JsonEncoder, all from `@ServerEndpoint(encoders = ..., decoders = ...)`.
- Local type argument: in DayTrader, MarketSummaryWebSocket -> QuoteDataBean, from `List<QuoteDataBean> list = ...`.
- Return types: in DayTrader, AsyncOrder, AsyncScheduledOrder, DTBroker3MDB and TradeDirectDBUtils -> OrderDataBean (from `completeOrder(...)` and `buy(...)`), and TestServlet and TradeDirectDBUtils -> QuoteDataBean (from `createQuote(...)`). In Plants by WebSphere, AccountBean, Populate and ResetDBBean -> Order (from `createOrder(...)`), and Populate and ResetDBBean -> Customer (from `createCustomer(...)`).

## A large app: Apache OFBiz

[Apache OFBiz](https://github.com/apache/ofbiz-framework) is an open-source ERP (enterprise resource planning system) started in 2001. Release 24.09.09 has 1,094 types in 203 packages and about 360,000 lines of Java, against 141 types in DayTrader. It has no answer key, so it is not scored; it checks that scan works at this size.

| | scan | jdeps |
|---|---|---|
| Classes | 1,094 | 1,085 |
| Links | 10,171 | 10,372 |
| Time on an idle laptop | about 10 seconds | about 1 second, after a Gradle build of OFBiz |
| Memory (Java heap) | about 1.5 GB | |

The first scan of OFBiz took 4.5 minutes, measured while the laptop was busy; with the same load, the fixes made with this check brought it to 25 to 35 seconds. They also let scan follow calls it reported as unresolved before: on multi-catch variables (`catch (A | B e)`), on fields of anonymous classes, and on variables used in method references (`name::equals`).

jdeps sees 9 classes fewer: OFBiz leaves their files out of its own build, mostly because they need payment and tax provider libraries it does not ship. scan reads them, and 10 of its unresolved entries come from them, such as `EntityQuery` used without an import.

On the 1,085 classes both tools see, they find 9,924 of the same links, 126 only scan finds and 448 only jdeps finds. Every difference was checked against the source:

| Cause | Found by | Links |
|---|---|---|
| A class that appears only in the signature of a method or field the class uses, never written in it, such as `EntityOperator.EQUALS`, an `EntityComparisonOperator` | jdeps | 448 |
| An annotation, such as `@ThreadSafe` | scan | 58 |
| A call to an inherited method from inside the subclass: scan links it to the class that declares the method, compiled code names the subclass | scan | 53 |
| A class named only in a local variable's type or a type argument, which compiled code does not keep | scan | 13 |
| A wrong overload: `makeCondition(list, operator)` taken for `makeCondition(name, value)`, because overloads are matched by argument count only | scan | 2 |

scan reports 141 entries it could not follow:

| Reason | Entries | Cause |
|---|---|---|
| `reflection` | 98 | Calls such as `Class.forName` and `newInstance`: OFBiz loads many classes by name |
| `unknown-receiver` | 30 | Calls on lambda parameters whose type is not known without library jars |
| `unknown-receiver` | 10 | Calls in the files OFBiz leaves out of its build |
| `unknown-receiver` | 2 | Calls on a field inherited from a library class |
| `parse-error` | 1 | A code sample in the documentation folder, which is not complete Java |

OFBiz defines its services, screens and requests in XML (1,051 XML files) and implements part of them in Groovy (474 scripts). Neither tool reads these, so the links above are only the ones written in Java.

## What each tool needs and gives

| | scan | jdeps |
|---|---|---|
| Reads | Java source | Compiled classes |
| Needs the app to build | No | Yes, with all its libraries |
| Per link | Kind (calls, extends, implements, uses-type, injects) and count | Class pair only |
| Roles (Spring, JPA, EJB, servlet and others) | Yes | No |
| Reports what it could not follow | Yes: 1 entry on PetClinic (a call on a lambda parameter of unknown type), 0 on JPetStore, DayTrader and Plants by WebSphere, 141 on OFBiz | No |

On class pairs alone, jdeps comes close: it differs on 2 of 40 links on PetClinic, and on the other apps most differences have the same causes. What scan adds is that it works without a build, and that it gives the kinds, counts, roles and unresolved entries that the later steps (pick, lock, prove) need.

## Limits

- The scored set is small: two apps of 25 classes each, 90 links in all.
- The answer keys follow the source, which is what scan reads. A key based on compiled code would count jdeps' 11 return-type links as correct, and scan would miss them.
- The JPetStore key was written before scan, and scan was developed against it, so its perfect score is not an independent test. The PetClinic key was written from the source before any tool's PetClinic results were scored, and scan was not changed to fit it.
- Only class pairs are scored. Kinds, counts and roles are not checked against an answer key.
- Neither tool reads links made only in configuration: XML files, JNDI names or class names in strings. DayTrader and Plants by WebSphere wire parts of the app this way; where code reaches another class only through such a name, neither tool sees the link. The answer keys leave these out too.
