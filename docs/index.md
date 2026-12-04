---
layout: home
title: Compile-time sandboxing

hero:
  text: "For the joy of secure programming"
  tagline: Compile-time sandboxing. Capabilities are explicit, fine-grained, and checked by the compiler before the program runs.
  actions:
    - theme: brand
      text: Get Started
      link: /usage/install
    - theme: alt
      text: Language Tour
      link: /overview/language-tour
    - theme: alt
      text: Security Model
      link: /security/security-problem

features:
  - icon: '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M17.25 6.75 22.5 12l-5.25 5.25m-10.5 0L1.5 12l5.25-5.25m7.5-3-4.5 16.5"/></svg>'
    title: Expressive
    details: Functions, collections, loops, pattern matching and published libraries. Supports complex business logic, data queries and processing.
    link: /overview/language-tour
    linkText: Language tour

  - icon: '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M16.5 10.5V6.75a4.5 4.5 0 0 0-9 0v3.75m-.75 11.25h10.5a2.25 2.25 0 0 0 2.25-2.25v-6.75a2.25 2.25 0 0 0-2.25-2.25H6.75a2.25 2.25 0 0 0-2.25 2.25v6.75a2.25 2.25 0 0 0 2.25 2.25z"/></svg>'
    title: Secure
    details: "No ambient authority: no globals, FFI, reflection or type casts in confined code. Capabilities are checked at compile time."
    link: /overview/capabilities
    linkText: Learn more

  - icon: '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M9 2.25v4.5m6-4.5v4.5"/><path d="M6 6.75h12v3.75a6 6 0 0 1-12 0V6.75Z"/><path d="M12 16.5v5.25"/></svg>'
    title: Interoperable
    details: Compiles to Python and Ruby. Trusted code calls existing Python/Ruby libraries and services.
    link: /guides/python-interoperability
    linkText: Learn more
---

<section class="integrations split">
  <div class="integrations-head">
    <p class="integrations-eyebrow">How it works</p>
    <h2 class="integrations-title">Compile-Time Sandboxing</h2>
    <p class="integrations-lede">Confined code has no ambient authority. Reflection, globals, network, files, type casts and control effects are rejected by the compiler. The capabilities passed in as parameters are the only way out.</p>
  </div>
  <ScrollFigure><img class="integrations-diagram sandboxing-diagram" src="/img/compile-time-sandboxing.svg" width="872" height="392" alt="No ambient authority. A confined function has no ambient authority — reflection, globals, network, files, type casts, and control effects are all rejected by the compiler — while its typed parameters, Sales and Mailer, are the only door to the outside world."></ScrollFigure>
  <p class="integrations-more"><a href="/overview/capabilities">How capabilities work <span class="vpi-arrow-right" aria-hidden="true"></span></a></p>
</section>

<section class="integrations split">
  <div class="integrations-head">
    <p class="integrations-eyebrow">Integrations</p>
    <h2 class="integrations-title">Integrate Jo with Agent Frameworks</h2>
    <p class="integrations-lede">Keep your model, agent loop, and tool calling code. Add one tool that compiles and runs Jo programs, and the compiler confines every generated program before it runs.</p>
  </div>
  <ScrollFigure><img class="integrations-diagram" src="/img/integration-flow.svg" width="915" height="382" alt="An agent sends Jo source to a tool that compiles against a confined API and returns compiler errors, links a trusted API implementation, runs the program, and returns its output or runtime error."></ScrollFigure>
  <IntegrationCards />
  <p class="integrations-more"><a href="/integration/">How the integration works <span class="vpi-arrow-right" aria-hidden="true"></span></a></p>
</section>

<section class="integrations">
  <p class="integrations-eyebrow">Blog</p>
  <h2 class="integrations-title">Latest Posts</h2>
  <HomePosts />
  <p class="integrations-more"><a href="/blog/">All posts <span class="vpi-arrow-right" aria-hidden="true"></span></a></p>
</section>
