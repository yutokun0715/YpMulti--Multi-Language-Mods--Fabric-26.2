// JavaScript entrypoint can embed Emer blocks too.
console.log("JavaScript entrypoint started");

emer {
    表示("Hello from Emer embedded in JavaScript!");
    変数 answer = 40 + 2;
    表示(answer);
}
