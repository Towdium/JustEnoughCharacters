var Ops = Java.type('org.objectweb.asm.Opcodes');
var InsnMethod = Java.type('org.objectweb.asm.tree.MethodInsnNode');
var InsnDynamic = Java.type('org.objectweb.asm.tree.InvokeDynamicInsnNode');
var Handle = Java.type('org.objectweb.asm.Handle');
var Api = Java.type('net.minecraftforge.coremod.api.ASMAPI');

function transConstruct(method, src, dst) {
    var i = method.instructions.iterator();
    while (i.hasNext()) {
        var n = i.next();
        if (n.getOpcode() === Ops.NEW) {
            if (n.desc === src) {
                n.desc = dst;
            }
        } else if (n.getOpcode() === Ops.INVOKESPECIAL) {
            if (n.owner === src) n.owner = dst;
        }
    }
}

function transInvoke(method, srcOwner, srcName, srcDesc, dstOwner, dstName, dstDesc) {
    var i = method.instructions.iterator();
    while (i.hasNext()) {
        var n = i.next();
        var op = n.getOpcode();
        if (n instanceof InsnMethod && n.owner === srcOwner && n.name === srcName && n.desc === srcDesc
            && (Ops.INVOKEVIRTUAL === op || Ops.INVOKESPECIAL === op || Ops.INVOKESTATIC === op)) {
            n.setOpcode(Ops.INVOKESTATIC);
            n.owner = dstOwner;
            n.name = dstName;
            n.desc = dstDesc
        } else if (n instanceof InsnDynamic && op === Ops.INVOKEDYNAMIC) {
            if (n.bsmArgs && n.bsmArgs.length > 1) {
                var h = n.bsmArgs[1];
                if (h instanceof Handle) {
                    if (h.getOwner() === srcOwner && h.getName() === srcName && h.getDesc() === srcDesc)
                        n.bsmArgs[1] = new Handle(Ops.H_INVOKESTATIC, dstOwner, dstName, dstDesc);
                }
            }
        }
    }
}

function transInvokeLambda(method, srcOwner, srcName, srcDesc, dstOwner, dstName, dstDesc) {
    var i = method.instructions.iterator();
    while (i.hasNext()) {
        var n = i.next();
        var op = n.getOpcode();
        if (n instanceof InsnDynamic && op === Ops.INVOKEDYNAMIC) {
            if (n.bsmArgs && n.bsmArgs.length > 1) {
                var h = n.bsmArgs[1];
                if (h instanceof Handle) {
                    if (h.getOwner() === srcOwner && h.getName() === srcName && h.getDesc() === srcDesc)
                        n.bsmArgs[1] = new Handle(h.tag, dstOwner, dstName, dstDesc);
                }
            }
        }
    }
}

var transContains = function (method) {
    transInvoke(method,
        'java/lang/String',
        'contains',
        '(Ljava/lang/CharSequence;)Z',
        'me/towdium/jecharacters/utils/Match',
        'contains',
        '(Ljava/lang/String;Ljava/lang/CharSequence;)Z'
    );
    transInvoke(method,
        'kotlin/text/StringsKt',
        'contains',
        '(Ljava/lang/CharSequence;Ljava/lang/CharSequence;Z)Z',
        'me/towdium/jecharacters/utils/Match',
        'contains',
        '(Ljava/lang/CharSequence;Ljava/lang/CharSequence;Z)Z'
    );
    transInvoke(method,
        'kotlin/text/StringsKt',
        'contains',
        '(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z',
        'me/towdium/jecharacters/utils/Match',
        'contains',
        '(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z'
    );
    transInvoke(method,
        'kotlin/text/StringsKt',
        'contains$default',
        '(Ljava/lang/CharSequence;Ljava/lang/CharSequence;ZILjava/lang/Object;)Z',
        'me/towdium/jecharacters/utils/Match',
        'containsDefault',
        '(Ljava/lang/CharSequence;Ljava/lang/CharSequence;ZILjava/lang/Object;)Z'
    );
    transInvoke(
        method,
        'org/apache/commons/lang3/StringUtils',
        'containsIgnoreCase',
        '(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z',
        'me/towdium/jecharacters/utils/Match',
        'contains',
        '(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Z'
    );
    transInvoke(method,
        'java/lang/String',
        'indexOf',
        '(Ljava/lang/String;)I',
        'me/towdium/jecharacters/utils/Match',
        'indexOf',
        '(Ljava/lang/String;Ljava/lang/String;)I'
    );
    if (method.name === 'scanQueryStringTier') {
        var it = method.instructions.iterator();
        while (it.hasNext()) {
            var insn = it.next();
            if (insn.getOpcode() === Ops.IF_ICMPEQ) {
                var prev = insn.getPrevious();
                if (prev instanceof InsnMethod && prev.owner === 'java/lang/String' && prev.name === 'length' && prev.desc === '()I') {
                    insn.setOpcode(Ops.IF_ICMPGE);
                }
            }
        }
    }
    return method;
};

var transSuffix = function (method, suffixClass) {
    transConstruct(method,
        suffixClass,
        'me/towdium/jecharacters/utils/FakeArray'
    );
    return method;
};

var transRegExp = function (method) {
    transInvoke(method,
        'java/util/regex/Pattern',
        'matcher',
        '(Ljava/lang/CharSequence;)Ljava/util/regex/Matcher;',
        'me/towdium/jecharacters/utils/Match',
        'matcher',
        '(Ljava/util/regex/Pattern;Ljava/lang/CharSequence;)Ljava/util/regex/Matcher;'
    );
    transInvoke(method,
        'java/lang/String',
        'matches',
        '(Ljava/lang/String;)Z',
        'me/towdium/jecharacters/utils/Match',
        'matches',
        '(Ljava/lang/String;Ljava/lang/String;)Z'
    );
    return method;
};

var transEquals = function (method) {
    transInvoke(method,
        'java/lang/String',
        'equals',
        '(Ljava/lang/Object;)Z',
        'me/towdium/jecharacters/utils/Match',
        'equals',
        '(Ljava/lang/String;Ljava/lang/Object;)Z'
    );
    return method;
};

var transStartsWith = function (method) {
    transInvoke(method,
        'java/lang/String',
        'startsWith',
        '(Ljava/lang/String;)Z',
        'me/towdium/jecharacters/utils/Match',
        'startsWith',
        '(Ljava/lang/String;Ljava/lang/String;)Z'
    );
    transInvoke(method,
        'java/lang/String',
        'startsWith',
        '(Ljava/lang/String;I)Z',
        'me/towdium/jecharacters/utils/Match',
        'startsWith',
        '(Ljava/lang/String;Ljava/lang/String;I)Z'
    );
    return method;
};

function logMsg(msg) {
    Api.log('INFO', msg, ['a'])
}

var Type = Java.type('org.objectweb.asm.Type');
var MethodNode = Java.type('org.objectweb.asm.tree.MethodNode');
var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
var LdcInsnNode = Java.type('org.objectweb.asm.tree.LdcInsnNode');
var TypeInsnNode = Java.type('org.objectweb.asm.tree.TypeInsnNode');
var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
var LUCENE_HOOKS_OWNER = 'me/towdium/jecharacters/utils/ShadowLuceneHooks';

function findMethodNode(classNode, methodName, methodDesc) {
    var methods = classNode.methods;
    for (var i = 0; i < methods.size(); i++) {
        var m = methods.get(i);
        if (m.name === methodName && m.desc === methodDesc) {
            return m;
        }
    }
    return null;
}

function detachAndCreateWrapper(original, origName) {
    var wrapperAccess = original.access;
    var wrapperName = original.name;
    var wrapperSignature = original.signature;

    original.name = origName;
    original.access = (original.access & ~(Ops.ACC_PUBLIC | Ops.ACC_PROTECTED)) | Ops.ACC_PRIVATE;

    var wrapper = new MethodNode(wrapperAccess, wrapperName, original.desc, wrapperSignature, null);
    if (original.exceptions && original.exceptions.size() > 0) {
        wrapper.exceptions.addAll(original.exceptions);
    }
    return wrapper;
}

function pushAllArgs(list, isStatic, desc) {
    var slot = 0;
    if (!isStatic) {
        list.add(new VarInsnNode(Ops.ALOAD, 0));
        slot = 1;
    }
    var argTypes = Type.getArgumentTypes(desc);
    for (var i = 0; i < argTypes.length; i++) {
        var argType = argTypes[i];
        list.add(new VarInsnNode(argType.getOpcode(Ops.ILOAD), slot));
        slot += argType.getSize();
    }
    return slot;
}

function appendEnhanceQueryCall(list, rule, queryInternalName) {
    list.add(new VarInsnNode(Ops.ALOAD, rule.queryArgIndex));
    if (rule.analyzerArgIndex >= 0) {
        list.add(new VarInsnNode(Ops.ALOAD, rule.analyzerArgIndex));
    } else {
        list.add(new InsnNode(Ops.ACONST_NULL));
    }
    if (rule.languagesArgIndex >= 0) {
        list.add(new VarInsnNode(Ops.ALOAD, rule.languagesArgIndex));
    } else {
        list.add(new InsnNode(Ops.ACONST_NULL));
    }
    list.add(new LdcInsnNode(rule.lucenePackage));
    list.add(new LdcInsnNode(rule.fieldsSpec));
    list.add(new InsnNode(rule.allowPrefix ? Ops.ICONST_1 : Ops.ICONST_0));
    list.add(new InsnMethod(
        Ops.INVOKESTATIC,
        LUCENE_HOOKS_OWNER,
        'enhanceQuery',
        '(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;Ljava/util/Collection;Ljava/lang/String;Ljava/lang/String;Z)Ljava/lang/Object;',
        false
    ));
    list.add(new TypeInsnNode(Ops.CHECKCAST, queryInternalName));
}

function transLuceneClass(classNode, rules) {
    for (var i = 0; i < rules.length; i++) {
        var rule = rules[i];
        var method = findMethodNode(classNode, rule.methodName, rule.methodDesc);
        if (!method) continue;

        if (rule.kind === 'analyzer') {
            if (rule.mode === 'wrapReturn') {
                var origName = 'jech$orig$' + method.name;
                var isStatic = (method.access & Ops.ACC_STATIC) !== 0;
                var wrapper = detachAndCreateWrapper(method, origName);
                var locals = pushAllArgs(wrapper.instructions, isStatic, method.desc);
                wrapper.instructions.add(new InsnMethod(
                    isStatic ? Ops.INVOKESTATIC : Ops.INVOKESPECIAL,
                    classNode.name,
                    origName,
                    method.desc,
                    false
                ));
                if (rule.fieldArgIndex >= 0) {
                    wrapper.instructions.add(new VarInsnNode(Ops.ALOAD, rule.fieldArgIndex));
                } else {
                    wrapper.instructions.add(new InsnNode(Ops.ACONST_NULL));
                }
                wrapper.instructions.add(new LdcInsnNode(rule.lucenePackage));
                wrapper.instructions.add(new LdcInsnNode(rule.filterSpec));
                wrapper.instructions.add(new InsnMethod(
                    Ops.INVOKESTATIC,
                    LUCENE_HOOKS_OWNER,
                    'wrapAnalyzer',
                    '(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;',
                    false
                ));
                wrapper.instructions.add(new TypeInsnNode(Ops.CHECKCAST, Type.getReturnType(method.desc).getInternalName()));
                wrapper.instructions.add(new InsnNode(Ops.ARETURN));
                wrapper.maxStack = Math.max(locals, 4);
                wrapper.maxLocals = locals;
                classNode.methods.add(wrapper);
            } else if (rule.mode === 'setStaticField') {
                var origName = 'jech$orig$' + method.name;
                var isStatic = (method.access & Ops.ACC_STATIC) !== 0;
                var wrapper = detachAndCreateWrapper(method, origName);
                wrapper.instructions.add(new FieldInsnNode(Ops.GETSTATIC, rule.fieldOwner, rule.fieldName, rule.fieldDesc));
                wrapper.instructions.add(new LdcInsnNode(rule.lucenePackage));
                wrapper.instructions.add(new InsnMethod(
                    Ops.INVOKESTATIC,
                    LUCENE_HOOKS_OWNER,
                    'replaceAnalyzer',
                    '(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;',
                    false
                ));
                wrapper.instructions.add(new TypeInsnNode(Ops.CHECKCAST, Type.getType(rule.fieldDesc).getInternalName()));
                wrapper.instructions.add(new FieldInsnNode(Ops.PUTSTATIC, rule.fieldOwner, rule.fieldName, rule.fieldDesc));
                var locals = pushAllArgs(wrapper.instructions, isStatic, method.desc);
                wrapper.instructions.add(new InsnMethod(
                    isStatic ? Ops.INVOKESTATIC : Ops.INVOKESPECIAL,
                    classNode.name,
                    origName,
                    method.desc,
                    false
                ));
                var returnType = Type.getReturnType(method.desc);
                wrapper.instructions.add(new InsnNode(returnType.getOpcode(Ops.IRETURN)));
                wrapper.maxStack = Math.max(locals, 2);
                wrapper.maxLocals = locals;
                classNode.methods.add(wrapper);
            }
        } else if (rule.kind === 'query') {
            if (rule.mode === 'wrapReturn') {
                var origName = 'jech$orig$' + method.name;
                var isStatic = (method.access & Ops.ACC_STATIC) !== 0;
                var wrapper = detachAndCreateWrapper(method, origName);
                var locals = pushAllArgs(wrapper.instructions, isStatic, method.desc);
                wrapper.instructions.add(new InsnMethod(
                    isStatic ? Ops.INVOKESTATIC : Ops.INVOKESPECIAL,
                    classNode.name,
                    origName,
                    method.desc,
                    false
                ));
                appendEnhanceQueryCall(wrapper.instructions, rule, Type.getReturnType(method.desc).getInternalName());
                wrapper.instructions.add(new InsnNode(Ops.ARETURN));
                wrapper.maxStack = Math.max(locals, 7);
                wrapper.maxLocals = locals;
                classNode.methods.add(wrapper);
            } else if (rule.mode === 'wrapCall') {
                var modified = false;
                var queryInternal = Type.getReturnType(rule.callDesc).getInternalName();
                var insn = method.instructions.getFirst();
                while (insn !== null) {
                    if (insn instanceof InsnMethod
                        && insn.owner === rule.callOwner
                        && insn.name === rule.callName
                        && insn.desc === rule.callDesc) {
                        var patch = new InsnList();
                        appendEnhanceQueryCall(patch, rule, queryInternal);
                        var lastInserted = patch.getLast();
                        method.instructions.insert(insn, patch);
                        insn = lastInserted;
                        modified = true;
                    }
                    insn = insn.getNext();
                }
                if (modified) {
                    method.maxStack = Math.max(method.maxStack + 6, 8);
                }
            }
        }
    }
    return classNode;
}