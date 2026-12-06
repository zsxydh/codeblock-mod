/*
 * Copyright (C) 2026 zsxydh
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package codeblockmod.dsl;

import codeblockmod.api.CodeBlockProgram;
import codeblockmod.api.CodeContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 轻量 DSL 解释器（无 javac 时的回退 / 内置示例）。
 * 支持：变量(int)、cin(c)/cout(c,v)、if/else、for、算术(+ - * / %)与比较(== != < > <= >=)、逻辑(&& || !)。
 * 红石强度 0-15 即十六进制 0-F；每 tick 重跑全部语句。
 */
public final class Dsl {
    private Dsl() {
    }

    enum Tk { NUM, ID, OP, EOF }

    static final class Token {
        Tk type;
        String text;
        int value;
        int line;

        Token(Tk t, String s, int v, int l) {
            type = t;
            text = s;
            value = v;
            line = l;
        }
    }

    static final class DslError extends RuntimeException {
        DslError(String m) {
            super(m);
        }
    }

    static final class Lexer {
        private final String s;
        private int i = 0;
        private int line = 1;

        Lexer(String s) {
            this.s = s;
        }

        Token next() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == '\n') {
                    line++;
                    i++;
                    continue;
                }
                if (Character.isWhitespace(c)) {
                    i++;
                    continue;
                }
                if (Character.isDigit(c)) {
                    int start = i;
                    int v = 0;
                    while (i < s.length() && Character.isDigit(s.charAt(i))) {
                        v = v * 10 + (s.charAt(i) - '0');
                        i++;
                    }
                    return new Token(Tk.NUM, s.substring(start, i), v, line);
                }
                if (Character.isLetter(c) || c == '_') {
                    int start = i;
                    while (i < s.length() && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_')) i++;
                    return new Token(Tk.ID, s.substring(start, i), 0, line);
                }
                String two = i + 1 < s.length() ? "" + c + s.charAt(i + 1) : "";
                switch (two) {
                    case "==":
                    case "!=":
                    case "<=":
                    case ">=":
                    case "&&":
                    case "||":
                        i += 2;
                        return new Token(Tk.OP, two, 0, line);
                }
                if ("+-*/%<>=!(){};,.".indexOf(c) >= 0) {
                    i++;
                    return new Token(Tk.OP, "" + c, 0, line);
                }
                throw new DslError("无法识别的字符: '" + c + "' (行 " + line + ")");
            }
            return new Token(Tk.EOF, "", 0, line);
        }
    }

    interface Expr {
        int eval(Ctx c);
    }

    interface Stmt {
        void exec(Ctx c);
    }

    static final class Ctx {
        final CodeContext io;
        final Map<String, Integer> vars = new HashMap<>();

        Ctx(CodeContext io) {
            this.io = io;
        }
    }

    static final class Num implements Expr {
        final int v;

        Num(int v) {
            this.v = v;
        }

        public int eval(Ctx c) {
            return v;
        }
    }

    static final class Var implements Expr {
        final String n;

        Var(String n) {
            this.n = n;
        }

        public int eval(Ctx c) {
            Integer x = c.vars.get(n);
            if (x == null) throw new DslError("未定义变量: " + n);
            return x;
        }
    }

    static final class Neg implements Expr {
        final Expr e;

        Neg(Expr e) {
            this.e = e;
        }

        public int eval(Ctx c) {
            return -e.eval(c);
        }
    }

    static final class Not implements Expr {
        final Expr e;

        Not(Expr e) {
            this.e = e;
        }

        public int eval(Ctx c) {
            return e.eval(c) != 0 ? 0 : 1;
        }
    }

    static final class Cin implements Expr {
        final Expr ch;

        Cin(Expr ch) {
            this.ch = ch;
        }

        public int eval(Ctx c) {
            return c.io.readInput(ch.eval(c));
        }
    }

    static final class Bin implements Expr {
        final Expr a;
        final String op;
        final Expr b;

        Bin(Expr a, String op, Expr b) {
            this.a = a;
            this.op = op;
            this.b = b;
        }

        public int eval(Ctx c) {
            int x = a.eval(c), y = b.eval(c);
            switch (op) {
                case "+":
                    return x + y;
                case "-":
                    return x - y;
                case "*":
                    return x * y;
                case "/":
                    return y == 0 ? 0 : x / y;
                case "%":
                    return y == 0 ? 0 : x % y;
                case "==":
                    return x == y ? 1 : 0;
                case "!=":
                    return x != y ? 1 : 0;
                case "<":
                    return x < y ? 1 : 0;
                case ">":
                    return x > y ? 1 : 0;
                case "<=":
                    return x <= y ? 1 : 0;
                case ">=":
                    return x >= y ? 1 : 0;
                case "&&":
                    return (x != 0 && y != 0) ? 1 : 0;
                case "||":
                    return (x != 0 || y != 0) ? 1 : 0;
            }
            throw new DslError("未知运算符: " + op);
        }
    }

    static final class Decl implements Stmt {
        final String n;
        final Expr e;

        Decl(String n, Expr e) {
            this.n = n;
            this.e = e;
        }

        public void exec(Ctx c) {
            c.vars.put(n, e.eval(c));
        }
    }

    static final class Assign implements Stmt {
        final String n;
        final Expr e;

        Assign(String n, Expr e) {
            this.n = n;
            this.e = e;
        }

        public void exec(Ctx c) {
            if (!c.vars.containsKey(n)) throw new DslError("未声明变量(先 int): " + n);
            c.vars.put(n, e.eval(c));
        }
    }

    static final class Output implements Stmt {
        final Expr ch;
        final Expr v;

        Output(Expr ch, Expr v) {
            this.ch = ch;
            this.v = v;
        }

        public void exec(Ctx c) {
            c.io.writeOutput(ch.eval(c), v.eval(c));
        }
    }

    static final class If implements Stmt {
        final Expr cond;
        final List<Stmt> thenB;
        final List<Stmt> elseB;

        If(Expr cond, List<Stmt> t, List<Stmt> e) {
            this.cond = cond;
            this.thenB = t;
            this.elseB = e;
        }

        public void exec(Ctx c) {
            if (cond.eval(c) != 0) for (Stmt s : thenB) s.exec(c);
            else for (Stmt s : elseB) s.exec(c);
        }
    }

    static final class For implements Stmt {
        final Stmt init;
        final Expr cond;
        final Stmt upd;
        final List<Stmt> body;

        For(Stmt init, Expr cond, Stmt upd, List<Stmt> body) {
            this.init = init;
            this.cond = cond;
            this.upd = upd;
            this.body = body;
        }

        public void exec(Ctx c) {
            if (init != null) init.exec(c);
            while (cond.eval(c) != 0) {
                for (Stmt s : body) s.exec(c);
                if (upd != null) upd.exec(c);
            }
        }
    }

    static final class ExprStmt implements Stmt {
        final Expr e;

        ExprStmt(Expr e) {
            this.e = e;
        }

        public void exec(Ctx c) {
            e.eval(c);
        }
    }

    static final class Parser {
        private final Lexer lex;
        private Token cur;

        Parser(Lexer lex) {
            this.lex = lex;
            this.cur = lex.next();
        }

        private void advance() {
            cur = lex.next();
        }

        private void expect(String t) {
            if (!cur.text.equals(t))
                throw new DslError("语法错误: 期望 '" + t + "' 但得到 '" + cur.text + "' (行 " + cur.line + ")");
            advance();
        }

        private boolean isKw(String k) {
            return cur.type == Tk.ID && cur.text.equals(k);
        }

        List<Stmt> parseProgram() {
            List<Stmt> stmts = new ArrayList<>();
            while (cur.type != Tk.EOF) stmts.add(parseStmt());
            return stmts;
        }

        private Stmt parseStmt() {
            if (isKw("int")) {
                advance();
                return parseDecl();
            }
            if (isKw("if")) {
                advance();
                return parseIf();
            }
            if (isKw("for")) {
                advance();
                return parseFor();
            }
            if (isKw("cout")) {
                advance();
                return parseOutput();
            }
            Expr lhs = parseExpr();
            if (cur.text.equals("=")) {
                if (!(lhs instanceof Var)) throw new DslError("赋值左侧必须是变量 (行 " + cur.line + ")");
                advance();
                Expr rhs = parseExpr();
                expect(";");
                return new Assign(((Var) lhs).n, rhs);
            }
            expect(";");
            return new ExprStmt(lhs);
        }

        private Stmt parseDecl() {
            if (cur.type != Tk.ID) throw new DslError("变量名错误 (行 " + cur.line + ")");
            String n = cur.text;
            advance();
            Expr e = null;
            if (cur.text.equals("=")) {
                advance();
                e = parseExpr();
            }
            expect(";");
            return new Decl(n, e == null ? new Num(0) : e);
        }

        private Stmt parseOutput() {
            expect("(");
            Expr ch = parseExpr();
            expect(",");
            Expr v = parseExpr();
            expect(")");
            expect(";");
            return new Output(ch, v);
        }

        private Stmt parseIf() {
            expect("(");
            Expr cond = parseExpr();
            expect(")");
            List<Stmt> thenB = parseBlock();
            List<Stmt> elseB = new ArrayList<>();
            if (isKw("else")) {
                advance();
                elseB = parseBlock();
            }
            return new If(cond, thenB, elseB);
        }

        private Stmt parseFor() {
            expect("(");
            Stmt init = null;
            if (!cur.text.equals(";")) {
                if (isKw("int")) {
                    advance();
                    init = parseDecl();
                } else {
                    Expr l = parseExpr();
                    if (cur.text.equals("=")) {
                        if (!(l instanceof Var)) throw new DslError("for 初始必须是声明/赋值 (行 " + cur.line + ")");
                        advance();
                        Expr r = parseExpr();
                        expect(";");
                        init = new Assign(((Var) l).n, r);
                    } else {
                        expect(";");
                    }
                }
            } else {
                advance();
            }
            Expr cond = cur.text.equals(";") ? new Num(1) : parseExpr();
            expect(";");
            Stmt upd = null;
            if (!cur.text.equals(")")) {
                Expr l = parseExpr();
                if (cur.text.equals("=")) {
                    if (!(l instanceof Var)) throw new DslError("for 更新必须是赋值 (行 " + cur.line + ")");
                    advance();
                    Expr r = parseExpr();
                    upd = new Assign(((Var) l).n, r);
                }
            }
            expect(")");
            List<Stmt> body = parseBlock();
            return new For(init, cond, upd, body);
        }

        private List<Stmt> parseBlock() {
            expect("{");
            List<Stmt> stmts = new ArrayList<>();
            while (!cur.text.equals("}")) {
                if (cur.type == Tk.EOF) throw new DslError("缺少 }");
                stmts.add(parseStmt());
            }
            advance();
            return stmts;
        }

        private Expr parseExpr() {
            return parseOr();
        }

        private Expr parseOr() {
            Expr a = parseAnd();
            while (cur.text.equals("||")) {
                advance();
                a = new Bin(a, "||", parseAnd());
            }
            return a;
        }

        private Expr parseAnd() {
            Expr a = parseEq();
            while (cur.text.equals("&&")) {
                advance();
                a = new Bin(a, "&&", parseEq());
            }
            return a;
        }

        private Expr parseEq() {
            Expr a = parseCmp();
            while (cur.text.equals("==") || cur.text.equals("!=")) {
                String op = cur.text;
                advance();
                a = new Bin(a, op, parseCmp());
            }
            return a;
        }

        private Expr parseCmp() {
            Expr a = parseAdd();
            while (cur.text.equals("<") || cur.text.equals(">") || cur.text.equals("<=") || cur.text.equals(">=")) {
                String op = cur.text;
                advance();
                a = new Bin(a, op, parseAdd());
            }
            return a;
        }

        private Expr parseAdd() {
            Expr a = parseMul();
            while (cur.text.equals("+") || cur.text.equals("-")) {
                String op = cur.text;
                advance();
                a = new Bin(a, op, parseMul());
            }
            return a;
        }

        private Expr parseMul() {
            Expr a = parseUnary();
            while (cur.text.equals("*") || cur.text.equals("/") || cur.text.equals("%")) {
                String op = cur.text;
                advance();
                a = new Bin(a, op, parseUnary());
            }
            return a;
        }

        private Expr parseUnary() {
            if (cur.text.equals("-")) {
                advance();
                return new Neg(parseUnary());
            }
            if (cur.text.equals("!")) {
                advance();
                return new Not(parseUnary());
            }
            return parsePrimary();
        }

        private Expr parsePrimary() {
            if (cur.type == Tk.NUM) {
                int v = cur.value;
                advance();
                return new Num(v);
            }
            if (cur.type == Tk.ID) {
                String name = cur.text;
                advance();
                if (name.equals("cin")) {
                    expect("(");
                    Expr ch = parseExpr();
                    expect(")");
                    return new Cin(ch);
                }
                return new Var(name);
            }
            if (cur.text.equals("(")) {
                advance();
                Expr e = parseExpr();
                expect(")");
                return e;
            }
            throw new DslError("表达式语法错误: '" + cur.text + "' (行 " + cur.line + ")");
        }
    }

    static final class Interpreter {
        static void run(List<Stmt> stmts, CodeContext io) {
            Ctx c = new Ctx(io);
            for (Stmt s : stmts) s.exec(c);
        }
    }

    static final class DslProgram implements CodeBlockProgram {
        private final List<Stmt> stmts;

        DslProgram(List<Stmt> stmts) {
            this.stmts = stmts;
        }

        public void onTick(CodeContext ctx, long tick) {
            Interpreter.run(stmts, ctx);
        }
    }

    public static CodeBlockProgram compile(String src) {
        Parser p = new Parser(new Lexer(src));
        List<Stmt> stmts = p.parseProgram();
        return new DslProgram(stmts);
    }
}
