grammar Javamm;

@header {
    package pt.up.fe.comp2026;
}

CLASS : 'class' ;
INT : 'int' ;
BOOLEAN : 'boolean' ;
STATIC : 'static' ;
RETURN : 'return' ;
PACKAGE: 'package';
IMPORT: 'import';
PUBLIC: 'public';
PRIVATE: 'private';
PROTECTED: 'protected';
EXTENDS: 'extends';
VOID: 'void' ;
THIS: 'this' ;
NEW: 'new' ;
TRUE: 'true' ;
FALSE: 'false' ;
IF: 'if' ;
ELSE: 'else' ;
WHILE: 'while' ;
FOR : 'for' ;
LENGTH: 'length' ;

INTEGER : '0' | [1-9][0-9]* ;
STRING : '"' (~('"' | '\\') | '\\' .)* '"' ;
ID : [a-zA-Z_$][a-zA-Z0-9_$]* ;

WS : [ \t\n\r\f]+ -> skip ;

SINGLE_COMMENT: '//' ~[\r\n]*-> skip;
BLOCK_COMMENT : '/*' .*? '*/' -> skip;

//package is mandatory
packageDecl
    : PACKAGE path += ID ('.' path +=ID)* ';'
    ;

program
    : packageDecl importDecl* classNode=classDecl EOF
    ;

importDecl:
    IMPORT name+=ID ('.' name +=ID)* ';'
;

classDecl
    : CLASS name=ID (EXTENDS parentName=ID)?
        '{'
        classBody*
        '}'
    ;

classBody
    : methodDecl
    | varDecl
    ;

varDecl
    : typeNode = type name=ID ';'
    ;

methodParam
    : typeNode = type name=ID
;

type
    : INT '[' ']' #IntArrayType
    | INT #IntType
    | BOOLEAN #BooleanType
    | name=ID '[' ']' #ClassArrayType
    | name=ID #ClassType
    | VOID #VoidType
    ;

methodDecl locals[boolean isStatic=false]
    : visibility=(PUBLIC | PRIVATE | PROTECTED)? (STATIC {$isStatic=true;})?
        returnType=methodReturnType methodName=ID
        '(' parameterList? ')'
        '{' varDecl* stmt* '}'
    ;

methodReturnType
    : type
    | VOID
    ;

parameterList
    : params += methodParam (',' params += methodParam)*
    ;

stmt
    : '{' (stmt)* '}'                                            #CompoundStmt
    | IF '(' condition=expr ')' then=stmt ELSE elseStmt=stmt     #IfStmt
    | WHILE '(' condition=expr ')' body=stmt                     #WhileStmt
    | var=ID '=' value=expr ';'                                  #AssignStmt
    | arr=expr '[' idx=expr ']' '=' val=expr ';'                 #ArrayAssignStmt
    | expr ';'                                                   #ExprStmt
    | RETURN (expr)? ';'                                         #ReturnStmt
    | FOR '(' forInit? ';' expr? ';' forUpdate? ')' body=stmt    #ForStmt
    ;

forInit
    : type name=ID '=' value=expr  // int i = 0
    | name=ID '=' value=expr       //  i = 0
    ;

forUpdate
    : name=ID '=' value=expr       //  i = i + 1
    | expr                         //  i++
    ;

expr
    // Terminais e Parêntesis (Maior Precedência)
    : value=INTEGER                         #IntegerLiteral
    | value=STRING                          #StringLiteral
    | value=TRUE                            #BoolLiteral
    | value=FALSE                           #BoolLiteral
    | THIS                                  #ThisExpr
    | name=ID                               #VarRefExpr
    | '(' inner=expr ')'                    #Parenthesis

    // Instanciação
    | NEW INT '[' size=expr ']'             #NewIntArray
    | NEW INT '[' ']' '{' '}'               #NewIntArrayEmpty
    | NEW INT '[' ']' '{' elements+=expr (',' elements+=expr)* '}'  #NewIntArrayWithInit
    | NEW name=ID '(' ')'                   #NewObject
    | NEW name=ID '(' singleArg=expr ')'           #NewObjectWithSingleArg
    | NEW name=ID '(' first=expr ',' rest+=expr (',' rest+=expr)* ')'           #NewObjectWithArgs

    // Acessos e Chamadas
    | obj=expr '[' index=expr ']'          #ArrayAccess
    | obj=expr '.' LENGTH                  #ArrayLength
    | obj=expr '.' name=ID '(' ')'         #MethodCallNoArgs
    | obj=expr '.' name=ID '(' singleArg=expr ')' #MethodCallSingleArg
    | obj=expr '.' name=ID '(' first=expr ',' rest+=expr (',' rest+=expr)* ')' #MethodCallMultiArgs
    | obj=expr '.' name=ID                 #FieldAccess
     | methodName=ID '(' ')'                #ImplicitMethodCallNoArgs
     | methodName=ID '(' singleArg=expr ')' #ImplicitMethodCallSingleArg
     | methodName=ID '(' first=expr ',' rest+=expr (',' rest+=expr)* ')' #ImplicitMethodCall

    // Unário
    | op='!' inner=expr                     #NotExpr
    | op='++' inner=expr                    #PreIncrementExpr
    | op='--' inner=expr                    #PreDecrementExpr
    | op='+' inner=expr                     #UnaryPlusExpr
    | op='-' inner=expr                     #UnaryMinusExpr

    // Binários (Ordem de precedência: * / % + - < <= >= > == != && ||)
    | left=expr op=('*' | '/' | '%') right=expr         #BinaryExpr
    | left=expr op=('+' | '-') right=expr               #BinaryExpr
    | left=expr op=('<' | '<=' | '>' | '>=') right=expr #RelationalExpr
    | left=expr op=('==' | '!=') right=expr             #EqualityExpr
    | left=expr op='&&' right=expr                      #LogicalAndExpr
    | left=expr op='||' right=expr                      #LogicalOrExpr
    ;

