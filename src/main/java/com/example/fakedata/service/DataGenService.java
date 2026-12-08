package com.example.fakedata.service;

import static org.instancio.Select.field;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;

import org.instancio.Instancio;
import org.springframework.stereotype.Service;

import com.example.fakedata.domain.User;

import lombok.extern.slf4j.Slf4j;
import net.datafaker.Faker;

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
