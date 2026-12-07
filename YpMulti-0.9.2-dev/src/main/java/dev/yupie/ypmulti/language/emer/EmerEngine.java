package dev.yupie.ypmulti.language.emer;

import java.util.*;
import java.util.function.Consumer;
import dev.yupie.ypmulti.language.MixedLanguageBlocks;

/**
 * Emer interpreter for YpMulti.
 * Supports MOD blocks, functions/events, variables, if/else, while/for,
 * break/continue, arrays, indexing, calls, member access and expressions.
 * Host APIs must be explicitly registered by the embedding application.
 */
public final class EmerEngine {
    private EmerEngine() {}

    public static Engine create(Consumer<String> output) {
        return new Engine(output == null ? s -> {} : output);
    }

    public static final class Engine {
        private final Consumer<String> output;
        private Consumer<String> javascriptBridge = code -> { throw new IllegalStateException("JavaScript bridge is unavailable"); };
        private final Map<String, NativeFunction> natives = new HashMap<>();
        private final Map<String, FunctionStmt> functions = new HashMap<>();
        private final Map<String, List<FunctionStmt>> events = new HashMap<>();
        private final Environment globals = new Environment(null);

        private Engine(Consumer<String> output) {
            this.output = output;
            register("print", a -> { output.accept(string(arg(a,0))); return null; });
            register("表示", a -> { output.accept(string(arg(a,0))); return null; });
            register("broadcast", a -> { output.accept("[broadcast] " + string(arg(a,0))); return null; });
            register("全体通知", a -> { output.accept("[broadcast] " + string(arg(a,0))); return null; });
            register("len", a -> length(arg(a,0)));
            register("長さ", a -> length(arg(a,0)));
            register("to_string", a -> string(arg(a,0)));
            register("文字列", a -> string(arg(a,0)));
            register("to_number", a -> toNumber(arg(a,0)));
            register("数値", a -> toNumber(arg(a,0)));
            register("append", a -> { requireArray(arg(a,0)).add(arg(a,1)); return arg(a,0); });
            register("配列追加", a -> { requireArray(arg(a,0)).add(arg(a,1)); return arg(a,0); });
            register("remove_at", a -> requireArray(arg(a,0)).remove(index(arg(a,1), requireArray(arg(a,0)).size())));
            register("配列削除", a -> requireArray(arg(a,0)).remove(index(arg(a,1), requireArray(arg(a,0)).size())));
        }

        public void setJavaScriptBridge(Consumer<String> bridge) { this.javascriptBridge = Objects.requireNonNull(bridge); }

        public void register(String name, NativeFunction function) {
            natives.put(name, Objects.requireNonNull(function));
        }

        public void execute(String sourceName, String source) {
            String mixedSource = MixedLanguageBlocks.replace(source, "js", "__yp_run_js");
            register("__yp_run_js", a -> { javascriptBridge.accept(string(arg(a, 0))); return null; });
            Parser parser = new Parser(sourceName, mixedSource);
            List<Stmt> program = parser.parse();
            for (Stmt statement : program) {
                if (statement instanceof ModStmt mod) executeStatements(mod.body, globals);
                else if (statement instanceof FunctionStmt fn) defineFunction(fn);
                else executeStatement(statement, globals);
            }
        }

        public void fireEvent(String eventName, Object... arguments) {
            for (FunctionStmt handler : events.getOrDefault(eventName, List.of())) {
                Environment local = new Environment(globals);
                bindArguments(handler, arguments, local);
                try { executeStatements(handler.body, local); }
                catch (ReturnSignal ignored) {}
            }
        }

        private void defineFunction(FunctionStmt fn) {
            if (fn.event) events.computeIfAbsent(fn.name, k -> new ArrayList<>()).add(fn);
            else functions.put(fn.name, fn);
        }

        private void bindArguments(FunctionStmt fn, Object[] args, Environment env) {
            for (int i = 0; i < fn.parameters.size(); i++)
                env.define(fn.parameters.get(i), i < args.length ? args[i] : null);
        }

        private void executeStatements(List<Stmt> statements, Environment env) {
            for (Stmt stmt : statements) executeStatement(stmt, env);
        }

        private void executeStatement(Stmt stmt, Environment env) {
            if (stmt instanceof VarStmt v) env.define(v.name, evaluate(v.value, env));
            else if (stmt instanceof ExprStmt e) evaluate(e.expression, env);
            else if (stmt instanceof IfStmt i) {
                if (truthy(evaluate(i.condition, env))) executeStatements(i.thenBody, new Environment(env));
                else executeStatements(i.elseBody, new Environment(env));
            } else if (stmt instanceof WhileStmt w) {
                int guard = 0;
                while (truthy(evaluate(w.condition, env))) {
                    if (++guard > 1_000_000) throw new RuntimeException("Loop limit exceeded (1,000,000 iterations)");
                    try { executeStatements(w.body, new Environment(env)); }
                    catch (ContinueSignal ignored) { continue; }
                    catch (BreakSignal ignored) { break; }
                }
            } else if (stmt instanceof ForStmt f) {
                Environment loop = new Environment(env);
                if (f.initializer != null) executeStatement(f.initializer, loop);
                int guard = 0;
                while (f.condition == null || truthy(evaluate(f.condition, loop))) {
                    if (++guard > 1_000_000) throw new RuntimeException("Loop limit exceeded (1,000,000 iterations)");
                    try { executeStatements(f.body, new Environment(loop)); }
                    catch (ContinueSignal ignored) { /* run increment */ }
                    catch (BreakSignal ignored) { break; }
                    if (f.increment != null) evaluate(f.increment, loop);
                }
            } else if (stmt instanceof ReturnStmt r) throw new ReturnSignal(r.value == null ? null : evaluate(r.value, env));
            else if (stmt instanceof BreakStmt) throw new BreakSignal();
            else if (stmt instanceof ContinueStmt) throw new ContinueSignal();
            else if (stmt instanceof FunctionStmt f) defineFunction(f);
            else if (stmt instanceof ModStmt m) executeStatements(m.body, env);
            else throw new RuntimeException("Unsupported statement: " + stmt.getClass().getSimpleName());
        }

        private Object evaluate(Expr expr, Environment env) {
            if (expr instanceof Literal e) return e.value;
            if (expr instanceof ArrayLiteral e) {
                List<Object> values = new ArrayList<>();
                for (Expr item : e.items) values.add(evaluate(item, env));
                return values;
            }
            if (expr instanceof Name e) {
                if (env.has(e.name)) return env.get(e.name);
                if (natives.containsKey(e.name)) return new NativeRef(e.name);
                if (functions.containsKey(e.name)) return new FunctionRef(functions.get(e.name));
                throw new RuntimeException("Unknown name: " + e.name);
            }
            if (expr instanceof Assign e) {
                Object value = evaluate(e.value, env); env.assign(e.name, value); return value;
            }
            if (expr instanceof SetIndex e) {
                List<Object> list = requireArray(evaluate(e.target, env));
                int i = index(evaluate(e.index, env), list.size());
                Object value = evaluate(e.value, env); list.set(i, value); return value;
            }
            if (expr instanceof SetMember e) {
                Object target = evaluate(e.target, env);
                if (target instanceof Map<?,?> raw) {
                    @SuppressWarnings("unchecked") Map<Object,Object> map = (Map<Object,Object>) raw;
                    Object value = evaluate(e.value, env); map.put(e.name, value); return value;
                }
                throw new RuntimeException("Cannot assign member '" + e.name + "' on " + typeName(target));
            }
            if (expr instanceof Unary e) {
                Object v = evaluate(e.right, env);
                return switch (e.operator) {
                    case "!", "not", "ではない" -> !truthy(v);
                    case "-" -> -number(v);
                    default -> throw new RuntimeException("Unknown unary operator " + e.operator);
                };
            }
            if (expr instanceof Binary e) {
                Object left = evaluate(e.left, env);
                if (e.operator.equals("&&") || e.operator.equals("and") || e.operator.equals("かつ"))
                    return truthy(left) && truthy(evaluate(e.right, env));
                if (e.operator.equals("||") || e.operator.equals("or") || e.operator.equals("または"))
                    return truthy(left) || truthy(evaluate(e.right, env));
                Object right = evaluate(e.right, env);
                return binary(e.operator, left, right);
            }
            if (expr instanceof Member e) {
                Object target = evaluate(e.target, env);
                if (target instanceof Map<?,?> map) return map.get(e.name);
                if (target instanceof List<?> list && e.name.equals("length")) return (double) list.size();
                if (target instanceof String text && e.name.equals("length")) return (double) text.length();
                if (target instanceof EmerObject object) return object.get(e.name);
                throw new RuntimeException("Member access is not allowed on " + typeName(target));
            }
            if (expr instanceof Index e) {
                Object target = evaluate(e.target, env);
                int i = index(evaluate(e.index, env), target instanceof List<?> l ? l.size() : target instanceof String s ? s.length() : -1);
                if (target instanceof List<?> list) return list.get(i);
                if (target instanceof String text) return String.valueOf(text.charAt(i));
                throw new RuntimeException("Indexing is only supported for arrays and strings");
            }
            if (expr instanceof Call e) {
                Object callee = evaluate(e.callee, env);
                List<Object> args = new ArrayList<>();
                for (Expr arg : e.arguments) args.add(evaluate(arg, env));
                if (callee instanceof NativeRef ref) return natives.get(ref.name).call(args);
                if (callee instanceof FunctionRef ref) return callFunction(ref.function, args);
                if (callee instanceof EmerCallable callable) return callable.call(args);
                throw new RuntimeException("Value is not callable");
            }
            throw new RuntimeException("Unsupported expression: " + expr.getClass().getSimpleName());
        }

        private Object callFunction(FunctionStmt fn, List<Object> args) {
            Environment local = new Environment(globals);
            for (int i=0;i<fn.parameters.size();i++) local.define(fn.parameters.get(i), i<args.size()?args.get(i):null);
            try { executeStatements(fn.body, local); }
            catch (ReturnSignal result) { return result.value; }
            return null;
        }

        private Object binary(String op, Object a, Object b) {
            return switch (op) {
                case "+" -> (a instanceof String || b instanceof String) ? string(a)+string(b) : number(a)+number(b);
                case "-" -> number(a)-number(b);
                case "*" -> number(a)*number(b);
                case "/" -> number(a)/number(b);
                case "%" -> number(a)%number(b);
                case "==" , "===" -> Objects.equals(a,b);
                case "!=" , "!==" -> !Objects.equals(a,b);
                case ">" -> number(a)>number(b);
                case ">=" -> number(a)>=number(b);
                case "<" -> number(a)<number(b);
                case "<=" -> number(a)<=number(b);
                default -> throw new RuntimeException("Unknown operator " + op);
            };
        }
    }

    private static Object arg(List<Object> args, int i) { return i < args.size() ? args.get(i) : null; }
    private static int length(Object v) {
        if (v instanceof List<?> l) return l.size();
        if (v instanceof String s) return s.length();
        throw new RuntimeException("length expects an array or string");
    }
    @SuppressWarnings("unchecked")
    private static List<Object> requireArray(Object v) {
        if (v instanceof List<?>) return (List<Object>) v;
        throw new RuntimeException("Expected array, got " + typeName(v));
    }
    private static int index(Object value, int size) {
        int i = (int) number(value);
        if (size < 0 || i < 0 || i >= size) throw new IndexOutOfBoundsException("Index " + i + " out of bounds (size " + size + ")");
        return i;
    }
    private static Object toNumber(Object v) {
        if (v instanceof Number) return number(v);
        try { return Double.parseDouble(String.valueOf(v)); }
        catch (NumberFormatException e) { throw new RuntimeException("Cannot convert to number: " + v); }
    }

    @FunctionalInterface public interface NativeFunction { Object call(List<Object> arguments); }
    @FunctionalInterface public interface EmerCallable { Object call(List<Object> arguments); }
    public interface EmerObject { Object get(String member); }
    private record NativeRef(String name) {}
    private record FunctionRef(FunctionStmt function) {}

    private static final class Environment {
        final Environment parent; final Map<String,Object> values = new HashMap<>();
        Environment(Environment parent) { this.parent=parent; }
        void define(String n,Object v) { values.put(n,v); }
        boolean has(String n) { return values.containsKey(n) || parent!=null && parent.has(n); }
        Object get(String n) { if(values.containsKey(n)) return values.get(n); if(parent!=null)return parent.get(n); throw new RuntimeException("Undefined variable: "+n); }
        void assign(String n,Object v) { if(values.containsKey(n)){values.put(n,v);return;} if(parent!=null && parent.has(n)){parent.assign(n,v);return;} throw new RuntimeException("Undefined variable: "+n); }
    }
    private static class ControlSignal extends RuntimeException { ControlSignal(){super(null,null,false,false);} }
    private static final class BreakSignal extends ControlSignal {}
    private static final class ContinueSignal extends ControlSignal {}
    private static final class ReturnSignal extends ControlSignal { final Object value; ReturnSignal(Object v){value=v;} }
    private static boolean truthy(Object v) { return !(v==null || Boolean.FALSE.equals(v) || v instanceof Number n && n.doubleValue()==0 || "".equals(v)); }
    private static double number(Object v) { if(v instanceof Number n)return n.doubleValue(); throw new RuntimeException("Expected number, got "+typeName(v)); }
    private static String string(Object v) { return v==null?"null":v instanceof Double d && d==d.longValue()?Long.toString(d.longValue()):String.valueOf(v); }
    private static String typeName(Object v) { return v==null?"null":v.getClass().getSimpleName(); }

    private interface Stmt {}
    private interface Expr {}
    private record ModStmt(List<Stmt> body) implements Stmt {}
    private record FunctionStmt(String name,List<String> parameters,List<Stmt> body,boolean event) implements Stmt {}
    private record VarStmt(String name,Expr value) implements Stmt {}
    private record IfStmt(Expr condition,List<Stmt> thenBody,List<Stmt> elseBody) implements Stmt {}
    private record WhileStmt(Expr condition,List<Stmt> body) implements Stmt {}
    private record ForStmt(Stmt initializer,Expr condition,Expr increment,List<Stmt> body) implements Stmt {}
    private record ReturnStmt(Expr value) implements Stmt {}
    private record BreakStmt() implements Stmt {}
    private record ContinueStmt() implements Stmt {}
    private record ExprStmt(Expr expression) implements Stmt {}
    private record Literal(Object value) implements Expr {}
    private record ArrayLiteral(List<Expr> items) implements Expr {}
    private record Name(String name) implements Expr {}
    private record Assign(String name,Expr value) implements Expr {}
    private record SetIndex(Expr target,Expr index,Expr value) implements Expr {}
    private record SetMember(Expr target,String name,Expr value) implements Expr {}
    private record Unary(String operator,Expr right) implements Expr {}
    private record Binary(Expr left,String operator,Expr right) implements Expr {}
    private record Member(Expr target,String name) implements Expr {}
    private record Index(Expr target,Expr index) implements Expr {}
    private record Call(Expr callee,List<Expr> arguments) implements Expr {}

    private enum Type { IDENT, STRING, NUMBER, SYMBOL, EOF }
    private record Token(Type type,String text,int line,int column) {}

    private static final class Lexer {
        final String sourceName, source; final List<Token> tokens=new ArrayList<>();
        int pos=0,line=1,column=1;
        Lexer(String sourceName,String source){this.sourceName=sourceName;this.source=source;}
        List<Token> scan() {
            while(!end()) {
                char c=peek();
                if(Character.isWhitespace(c)){advance();continue;}
                if(c=='/' && peekNext()=='/'){while(!end()&&peek()!='\n')advance();continue;}
                int l=line,col=column;
                if(c=='"' || c=='\''){tokens.add(stringToken(l,col));continue;}
                if(Character.isDigit(c)){tokens.add(numberToken(l,col));continue;}
                if(Character.isLetter(c)||c=='_'||c>127){tokens.add(identifier(l,col));continue;}
                String two=""+c+peekNext();
                if(Set.of("==","!=","<=",">=","&&","||","+=","-=","*=","/=","->").contains(two)){advance();advance();tokens.add(new Token(Type.SYMBOL,two,l,col));continue;}
                if("{}(),;[].+-*/%!=<>".indexOf(c)>=0){advance();tokens.add(new Token(Type.SYMBOL,String.valueOf(c),l,col));continue;}
                fail("Unexpected character '"+c+"'",l,col);
            }
            tokens.add(new Token(Type.EOF,"",line,column)); return tokens;
        }
        Token stringToken(int l,int c){char q=advance();StringBuilder b=new StringBuilder();while(!end()&&peek()!=q){char x=advance();if(x=='\\'&&!end()){char e=advance();b.append(switch(e){case 'n'->'\n';case 't'->'\t';case 'r'->'\r';default->e;});}else b.append(x);}if(end())fail("Unterminated string",l,c);advance();return new Token(Type.STRING,b.toString(),l,c);}
        Token numberToken(int l,int c){StringBuilder b=new StringBuilder();while(!end()&&(Character.isDigit(peek())||peek()=='.'))b.append(advance());return new Token(Type.NUMBER,b.toString(),l,c);}
        Token identifier(int l,int c){StringBuilder b=new StringBuilder();while(!end()&&(Character.isLetterOrDigit(peek())||peek()=='_'||peek()>127))b.append(advance());return new Token(Type.IDENT,b.toString(),l,c);}
        char peek(){return source.charAt(pos);} char peekNext(){return pos+1<source.length()?source.charAt(pos+1):'\0';}
        char advance(){char c=source.charAt(pos++);if(c=='\n'){line++;column=1;}else column++;return c;}
        boolean end(){return pos>=source.length();}
        void fail(String m,int l,int c){throw new EmerException(sourceName,l,c,m);}
    }

    private static final class Parser {
        final String sourceName; final List<Token> t; int p=0;
        Parser(String n,String s){sourceName=n==null?"<script>":n;t=new Lexer(sourceName,s).scan();}
        List<Stmt> parse(){List<Stmt> out=new ArrayList<>();while(!check(Type.EOF))out.add(declaration());return out;}
        Stmt declaration(){
            if(matchWord("MOD","mod")){consume("{","Expected '{' after MOD");return new ModStmt(block());}
            if(matchWord("イベント","on"))return function(true);
            if(matchWord("関数","function"))return function(false);
            return statement();
        }
        FunctionStmt function(boolean event){Token name=consume(Type.IDENT,"Expected function/event name");consume("(","Expected '('");List<String>params=new ArrayList<>();if(!check(")"))do{params.add(consume(Type.IDENT,"Expected parameter name").text);}while(match(","));consume(")","Expected ')'");consume("{","Expected '{'");return new FunctionStmt(name.text,params,block(),event);}
        List<Stmt> block(){List<Stmt>b=new ArrayList<>();while(!check("}")&&!check(Type.EOF))b.add(declaration());consume("}","Expected '}'");return b;}
        Stmt statement(){
            if(matchWord("変数","let","var")){Token n=consume(Type.IDENT,"Expected variable name");consume("=","Expected '='");Expr v=expression();match(";");return new VarStmt(n.text,v);}
            if(matchWord("もし","if")){consume("(","Expected '(' after if");Expr c=expression();consume(")","Expected ')'");consume("{","Expected '{'");List<Stmt>yes=block(),no=List.of();if(matchWord("そうでなければ","else")){consume("{","Expected '{'");no=block();}return new IfStmt(c,yes,no);}
            if(matchWord("while","loop","繰り返す","ループ")){consume("(","Expected '(' after loop");Expr c=expression();consume(")","Expected ')'");consume("{","Expected '{'");return new WhileStmt(c,block());}
            if(matchWord("for","反復")){consume("(","Expected '(' after for");Stmt init=null;if(!check(";")){if(matchWord("let","var","変数")){Token n=consume(Type.IDENT,"Expected variable name");consume("=","Expected '='");init=new VarStmt(n.text,expression());}else init=new ExprStmt(expression());}consume(";","Expected ';' after for initializer");Expr cond=check(";")?null:expression();consume(";","Expected ';' after for condition");Expr inc=check(")")?null:expression();consume(")","Expected ')'");consume("{","Expected '{'");return new ForStmt(init,cond,inc,block());}
            if(matchWord("break","抜ける")){match(";");return new BreakStmt();}
            if(matchWord("continue","続ける")){match(";");return new ContinueStmt();}
            if(matchWord("戻る","return")){Expr v=check(";")||check("}")?null:expression();match(";");return new ReturnStmt(v);}
            Expr e=expression();match(";");return new ExprStmt(e);
        }
        Expr expression(){return assignment();}
        Expr assignment(){
            Expr e=or();
            if(match("=")||match("+=")||match("-=")||match("*=")||match("/=")){
                String op=previous().text; Expr value=assignment();
                if(!op.equals("=")) value=new Binary(e,op.substring(0,1),value);
                if(e instanceof Name n)return new Assign(n.name,value);
                if(e instanceof Index i)return new SetIndex(i.target,i.index,value);
                if(e instanceof Member m)return new SetMember(m.target,m.name,value);
                error(previous(),"Invalid assignment target");
            }
            return e;
        }
        Expr or(){Expr e=and();while(match("||")||matchWord("or","または")){String op=previous().text;e=new Binary(e,op,and());}return e;}
        Expr and(){Expr e=equality();while(match("&&")||matchWord("and","かつ")){String op=previous().text;e=new Binary(e,op,equality());}return e;}
        Expr equality(){Expr e=comparison();while(match("==")||match("!=")){String op=previous().text;e=new Binary(e,op,comparison());}return e;}
        Expr comparison(){Expr e=term();while(match(">")||match(">=")||match("<")||match("<=")){String op=previous().text;e=new Binary(e,op,term());}return e;}
        Expr term(){Expr e=factor();while(match("+")||match("-")){String op=previous().text;e=new Binary(e,op,factor());}return e;}
        Expr factor(){Expr e=unary();while(match("*")||match("/")||match("%")){String op=previous().text;e=new Binary(e,op,unary());}return e;}
        Expr unary(){if(match("!")||match("-")||matchWord("not","ではない"))return new Unary(previous().text,unary());return postfix();}
        Expr postfix(){Expr e=primary();while(true){if(match(".")){Token n=consume(Type.IDENT,"Expected member name");e=new Member(e,n.text);}else if(match("[")){Expr i=expression();consume("]","Expected ']'");e=new Index(e,i);}else if(match("(")){List<Expr>a=new ArrayList<>();if(!check(")"))do{a.add(expression());}while(match(","));consume(")","Expected ')'");e=new Call(e,a);}else break;}return e;}
        Expr primary(){
            if(match(Type.NUMBER))return new Literal(Double.parseDouble(previous().text));
            if(match(Type.STRING))return new Literal(previous().text);
            if(matchWord("true","真"))return new Literal(true);
            if(matchWord("false","偽"))return new Literal(false);
            if(matchWord("null","空"))return new Literal(null);
            if(match("[")){List<Expr> items=new ArrayList<>();if(!check("]"))do{items.add(expression());}while(match(","));consume("]","Expected ']'");return new ArrayLiteral(items);}
            if(match(Type.IDENT))return new Name(previous().text);
            if(match("(")){Expr e=expression();consume(")","Expected ')'");return e;}
            error(peek(),"Expected expression");return null;
        }
        boolean matchWord(String...w){if(check(Type.IDENT)&&Arrays.asList(w).contains(peek().text)){p++;return true;}return false;}
        boolean match(String s){if(check(s)){p++;return true;}return false;}
        boolean match(Type type){if(check(type)){p++;return true;}return false;}
        boolean check(String s){return peek().text.equals(s);}boolean check(Type type){return peek().type==type;}
        Token consume(String s,String m){if(check(s))return t.get(p++);error(peek(),m);return null;}
        Token consume(Type ty,String m){if(check(ty))return t.get(p++);error(peek(),m);return null;}
        Token peek(){return t.get(p);}Token previous(){return t.get(p-1);}
        void error(Token token,String message){throw new EmerException(sourceName,token.line,token.column,message);}
    }

    public static final class EmerException extends RuntimeException {
        public final String sourceName; public final int line,column;
        EmerException(String sourceName,int line,int column,String message){super(sourceName+":"+line+":"+column+": "+message);this.sourceName=sourceName;this.line=line;this.column=column;}
    }
}
