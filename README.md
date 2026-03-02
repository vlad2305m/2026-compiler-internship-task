# MiniKotlin to Java CPS Compiler

This is an internship assignment for implementing a CPS-style (Continuation-Passing Style) compiler from MiniKotlin (a subset of Kotlin) to Java.

## Limitations of implementation
- Current implementation does not allow long while loops (or just a program having many operations).
This is because `Continuation`s must be called, and there are no tail call optimizations in Java $>8$.
See `fix/loop_stackoverflow` for a possible fix by introducing a simple event loop.
- The compiler is stateful and assumes (and does) DFS traversal. The state can be passed around 
explicitly as arguments/return values instead, but that would make the code look worse.
- Type checking is regarded as out of scope. The consequences of this is that type-sensitive operators
like `<` or `==` invoke overloaded CPS functions to let Java do the resolution based on type.
This makes it impossible to write a while loop without a(n internal) function call.
- CPS and preserving Kotlin semantics is the first priority. Keeping the comipler simple is the second. This means that a lot of
the emitted code is needlessly CPS, all variables are boxed and weird things happen (like declaring and instantiating a local 
inner class to allow variable name shadowing without keeping a list of variables in a scope). This has a negative impact on performance.
- The compiler was written quickly without regard for performance. In practice, it would be better to build the compiler around a StringBuilder, 
visiting the parse tree in a depth-first fashion
to avoid frequent concatenation of very long strings.
- The compiler code is hand-made, but all tests were written by an LLM, partly unsupervised and partly in 
`edge case -> prompt -> review (-> edit)` fashion. In practice, it would be best to use existing tests for the Kotlin 
compiler as they have coverage of many non-obvious edge cases which were only identified after a bug report.
- It is possible to straightforwardly transform this compiler to output CPS calls only for parts of the code containing 
function calls if type information of expressions and identifiers is available.

## Overview

The goal is to implement a compiler that translates MiniKotlin source code into Java, where all functions are expressed using continuation-passing style.

## Project Structure

- `samples/` - Example MiniKotlin programs
- `src/main/antlr/MiniKotlin.g4` - Grammar definition for MiniKotlin
- `src/main/kotlin/compiler/` - Compiler implementation
- `src/test/` - Testing framework
- `stdlib/` - Standard library with `Prelude` class containing CPS function examples

## Task

Implement the `MiniKotlinCompiler` to translate MiniKotlin to Java such that:

1. All functions use continuation-passing style
2. The semantics of operators follows Kotlin 

See `Prelude` in the stdlib for examples of how CPS functions should look.

## Example

Suppose that the MiniKotlin code looks like this:
```kotlin
fun factorial(n: Int): Int {
    if (n <= 1) {
        return 1
    } else {
        return n * factorial(n - 1)
    }
}

// Main logic
fun main(): Unit {
    val result: Int = factorial(5)
    println(result)

    // Arithmetic and logical expressions
    val a: Int = 10 + 5
    val b: Boolean = a > 10
    println(a)
}
```

Then the supposed implementation can look like this: 
```java
public static void factorial(Integer n, Continuation<Integer> __continuation) { 
  if ((n <= 1)) {
    __continuation.accept(1);
    return;
  }
  else {
    factorial((n - 1), (arg0) -> {
      __continuation.accept((n * arg0));
      return;
      });
    }
}

public static void main(String[] args) { 
  factorial(5, (arg0) -> {
    Integer result = arg0;
    Prelude.println(result, (arg1) -> {
      Integer a = (10 + 5);
      Boolean b = (a > 10);
      Prelude.println(a, (arg2) -> {
      });
    });
  });
}
```


## Building and Running

```bash
# Build the project
./gradlew build

# Run with default example
./gradlew run

# Run with a specific file
./gradlew run --args="samples/example.mini"

# Run tests
./gradlew test
```

## Evaluation

The task will be tested on a hidden set of tests.
