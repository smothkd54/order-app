# Laboratory 6 — Ktor versus Spring Boot

Ktor builds the API from an explicit routing DSL: every endpoint is a Kotlin block,
and features such as ContentNegotiation and StatusPages are installed by name. Spring
Boot instead derives the HTTP surface from annotations (`@RestController`,
`@PostMapping`) and auto-configures Jackson and an error advice from the classpath.
Ktor handlers are suspending functions on a coroutine dispatcher, while Spring MVC
keeps a thread per request and offers WebFlux as the reactive alternative. Ktor has no
built-in dependency injection, so this lab passes `OrderService` into `module(...)`,
whereas Spring would wire it through its application context. Both keep the domain free
of HTTP types: Ktor's StatusPages plays the role of `@ControllerAdvice`, mapping domain
exceptions to 404, 409, and 500. The trade-off is convention and ecosystem against a
smaller, more explicit stack with fast startup.
