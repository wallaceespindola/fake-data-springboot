<!--
HackerNoon metadata (adapted republish)
Title: Your Test Data Is Lying to You: DataFaker and Instancio on Java 25
Canonical (first published): https://medium.com/@wallaceespindola/stop-faking-john-doe-how-to-generate-realistic-data-in-java-with-datafaker-easyrandom-94eef3d4e4bd
Original on HackerNoon: No
Category: Software Engineering
Tags: java, spring boot, testing, test data generation, unit testing, software testing, programming, software development
Meta description: John Doe is not a test strategy. Generate realistic test data in Java 25 with DataFaker 3 for the values and Instancio for whole objects.
tldr: "John Doe" test data hides bugs and makes demos look fake. Use DataFaker for realistic values and Instancio to build whole objects, since EasyRandom has been in maintenance mode for years. Updated for Java 25, Spring Boot 4.2 and DataFaker 3.0, including one upgrade gotcha.
Featured image: banner.jpg (1400x600)
-->

# Your Test Data Is Lying to You: DataFaker and Instancio on Java 25

**TL;DR:** "John Doe" test data hides bugs and makes demos look fake. Use DataFaker for realistic values and Instancio to build whole objects, since EasyRandom has been in maintenance mode for years. Updated for Java 25, Spring Boot 4.2 and DataFaker 3.0, including one upgrade gotcha.

Every codebase has him. **John Doe**, born `1970-01-01`, living at `123 Main St`, reachable at `test@example.com`. He's in your unit tests, your seed scripts and, somehow, your production demo for the big client.

John is loyal, but John is a liar. He has an ASCII-only name, a five-character street and an email that never trips a validation rule. Real users have accents, apostrophes, long addresses and phone numbers with plus signs. Your test data should too.

Here's the setup I use: **DataFaker** for values that look real, **Instancio** for filling whole objects, and a tiny Spring Boot API that serves both. The companion repo now runs on **Java 25, Spring Boot 4.2, DataFaker 3.0 and Instancio 6.2**.

![Fake-data flow: a request hits the Spring Boot API; with the default mode DataFaker builds each user field by field; with instancio=true Instancio creates the whole User object and DataFaker supplies the id, name and email; both paths return the users wrapped in a response with a timestamp](diagrams/fake-data-flow.png)

## Why bother with realistic fake data

Fake data runs through almost every part of the dev loop: unit tests, local seeding, UI demos, load tests, screenshots for the docs. When it's too clean, it hides exactly the bugs you want to find:

- A name column sized for "John Doe" truncates "Maria da Conceição Albuquerque".
- An email regex that "works" on `test@example.com` rejects a perfectly valid address with a plus tag.
- A UI that looks fine with five-letter cities breaks on "Rueil-Malmaison".

And let's be honest: a demo full of `John Doe` looks like nobody tried. A demo full of plausible people looks like a product.

## DataFaker: values that look real

DataFaker is the actively maintained successor to the old JavaFaker. It has a long list of providers (names, addresses, companies, finance and more) with localized data.

```java
import net.datafaker.Faker;

Faker faker = new Faker();
System.out.println(faker.name().fullName());
System.out.println(faker.internet().emailAddress());
System.out.println(faker.address().fullAddress());
```

Switch the locale and your fake people move abroad:

```java
Faker faker = new Faker(Locale.of("pt", "BR"));
```

Small Java 25 note: use `Locale.of(...)`. The `new Locale("pt")` constructor has been deprecated since Java 19, and your IDE will nag you about it.

Here's real output from the repo's locale test, one line per locale:

```text
US City: North Deliciaburgh, BR City: São João da Varjota, FR City: Montpellier
US Street: 215 Stark Pines, DE Street: Mozartstr. 46b, IT Street: Incrocio Flaviana 3
US Company: Rutherford LLC, JP Company: 合名会社野沢情報, DE Company: Dienel KG
```

"North Deliciaburgh" is my new favorite city. It's also exactly the kind of string that finds your UTF-8 bugs before your users do.

## Instancio: whole objects, not just fields

DataFaker is great one field at a time. Sometimes you want a fully populated object, nested fields included, without writing a builder chain for every test. That used to be EasyRandom's job. EasyRandom has been in maintenance mode (bug fixes only) since November 2020; it tagged new 6.0.x releases on GitHub in 2026, but Maven Central still tops out at 5.0.0. My repo had been running on a community fork whose latest release dates from early 2025. Time to stop renting that apartment.

**Instancio** does the same job and ships regular releases to Maven Central. One line builds a complete object:

```java
User user = Instancio.create(User.class);
```

The interesting part is mixing the two: Instancio fills every field, and DataFaker supplies the ones where realism matters. This is the current service from the repo:

```java
@Service
@Slf4j
public class DataGenService
{
   private final Faker faker = new Faker(Locale.ENGLISH);

   public User randomUserViaDatafaker()
   {
      User u = User.builder() //
            .id(UUID.randomUUID().toString()) //
            .fullName(faker.name().fullName()) //
            .email(faker.internet().emailAddress()) //
            .phone(faker.phoneNumber().cellPhone()) //
            .address(faker.address().fullAddress()) //
            .build();
      log.info("Generated user via Datafaker: {}", u);
      return u;
   }

   /**
    * Instancio fills every field of the object; Datafaker supplies the fields where realism matters.
    */
   public User randomUserViaInstancio()
   {
      User u = Instancio.of(User.class) //
            .supply(field(User::getId), () -> UUID.randomUUID().toString()) //
            .supply(field(User::getFullName), () -> faker.name().fullName()) //
            .supply(field(User::getEmail), () -> faker.internet().emailAddress()) //
            .create();
      log.info("Generated user via Instancio: {}", u);
      return u;
   }

   public List<User> manyUsers(int count, boolean instancio)
   {
      return IntStream.range(0, Math.max(0, count))
            .mapToObj(i -> instancio ? randomUserViaInstancio() : randomUserViaDatafaker())
            .toList();
   }
}
```

`field(User::getFullName)` is a type-safe selector: rename the field and the compiler tells you, instead of a test silently filling the wrong thing.

| | DataFaker | Instancio |
| --- | --- | --- |
| Good at | Realistic single values | Complete object graphs |
| You get | "Lina Cordeiro", "+351 912 345 678" | Every field populated, nested ones too |
| Best for | Demos, seeds, anything a human reads | Unit tests that need "any valid object" |
| Combine by | Supplying values inside Instancio | `Instancio.of(...).supply(...)` |

## The API

The controller stays boring on purpose. Records for DTOs, a timestamp on every response, one flag to switch generators:

```java
@GetMapping("/{count}")
@Operation(summary = "Generate N users (Datafaker by default)")
public ApiResponse<List<UserDto>> generateUsers(
      @PathVariable int count, @RequestParam(name = "instancio", defaultValue = "false") boolean instancio)
{
   return ApiResponse.of(
         service.manyUsers(count, instancio).stream().map(UserMapper::toDto).collect(Collectors.toList()));
}
```

```java
public record ApiResponse<T>(T data, Instant timestamp) {
   public static <T> ApiResponse<T> of(T data)
   {
      return new ApiResponse<>(data, Instant.now());
   }
}
```

Here's actual output from `GET /api/users/2?instancio=true` on the upgraded app:

```json
{
  "data": [
    {
      "id": "8f0f83ad-ff49-4af4-a8f4-dc5c125be7d1",
      "fullName": "Winfred Brakus",
      "email": "lucius.mcdermott@gmail.com",
      "phone": "FZHGYW",
      "address": "PTYJVLVLMF"
    }
  ],
  "timestamp": "2026-12-08T00:01:05.276511Z"
}
```

Notice the phone and address. Instancio filled them with random strings because nobody told it otherwise. That's not a bug, it's the trade-off in one screenshot: realism only where you ask for it. For a unit test that just needs "some phone", `FZHGYW` is fine. For a demo, supply it from DataFaker too.

## The upgrade gotcha: DataFaker 3.0 and Japanese emails

Moving from DataFaker 2.7 to 3.0 broke exactly one of the repo's 44 tests, and it's a good one. With the `ja` locale, `faker.internet().emailAddress()` now returns addresses like `@yahoo.co.jp`, with an **empty local part**. I ran it 200 times on each version: 2.7.0 produced 0 broken addresses, 3.0.0 produced 200 out of 200. The generated name is in kanji, and 3.0 drops the non-Latin characters when it builds the local part.

The fix in the test is one fallback:

```java
String email = faker.internet().emailAddress();
if (email.startsWith("@"))
{
   // Datafaker 3.0 drops non-Latin names (ja) from the local part, so supply one
   email = faker.internet().emailAddress(faker.regexify("[a-z]{8}"));
}
```

Two more things that bit me in the same upgrade: `faker.internet().username()` is no longer on `Internet` in 3.0, so code calling it stops compiling, and if you validate emails across locales, run that test before you bump the version, not after.

Which, if you think about it, is the whole point of this article: realistic data found a real bug. John Doe never would have.

## Running it

```bash
git clone https://github.com/wallaceespindola/fake-data-springboot
cd fake-data-springboot
mvn spring-boot:run
```

Then open `http://localhost:8080/` for the test page or `http://localhost:8080/swagger-ui/index.html` for the API docs. You'll need JDK 25.

## Where this pays off

- Seeding local and QA databases with data that looks like your users.
- UI tests and screenshots that survive long names and accents.
- Load tests with varied payloads instead of the same record ten thousand times.
- Replacing sensitive data in exports without inventing it by hand.

Retire John Doe. He's earned it, and your tests deserve someone with a real-looking address.

**Examples repository:** [github.com/wallaceespindola/fake-data-springboot](https://github.com/wallaceespindola/fake-data-springboot)

---

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect<br>
GitHub: [https://github.com/wallaceespindola/](https://github.com/wallaceespindola/)<br>
LinkedIn: [https://www.linkedin.com/in/wallaceespindola/](https://www.linkedin.com/in/wallaceespindola/)<br>
Speaker Deck: [https://speakerdeck.com/wallacese](https://speakerdeck.com/wallacese)
