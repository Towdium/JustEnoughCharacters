var api = Java.type('net.minecraftforge.coremod.api.ASMAPI')

function initializeCoreMod() {
    api.loadFile('coremods/lib.js');
    var json = api.loadData('me/towdium/jecharacters/targets.json');
    var removal = json['removals'] || []
    var ret = {}
    var suffixClass = json['suffixClassName']
    for (var name in json) {
        if (name === 'removals' || name === 'suffixClassName') {
            continue;
        }
        if (name === 'lucene' || name === 'shadowLucene') {
            addLuceneTarget(ret, name, json[name], removal)
        } else {
            addTarget(ret, name, json[name], removal, suffixClass)
        }
    }
    return ret
}

function addTarget(ret, type, data, removal, suffixClass) {
    var all = []
    var defaultArray = data['default'] || []
    for (var i = 0; i < defaultArray.length; i++) {
        all.push(defaultArray[i])
    }
    var additional = data['additional'] || []
    for (var i = 0; i < additional.length; i++) {
        all.push(additional[i])
    }
    var targets = []

    out : for (var i = 0; i < all.length; i++) {
        var entry = all[i]
        for (var j = 0; j < removal.length; j++) {
            var toRemove = removal[j]
            if (toRemove === entry)
                continue out
        }
        targets.push(entry)
    }


    var transformer = getTransformerFunc(type, suffixClass)
    for (var i = 0; i < targets.length; i++) {
        var name = type + '-' + i
        var entry = targets[i]
        var split = entry.split(':')
        var index = split[1].indexOf('(')
        var methodName = split[1].substring(0, index)
        var methodDesc = split[1].substring(index)
        ret[name] = {
            'target': {
                'type': 'METHOD',
                'class': split[0],
                'methodName': methodName,
                'methodDesc': methodDesc
            },
            'transformer': transformer
        }
    }
}

function isRemoved(entry, removal) {
    for (var i = 0; i < removal.length; i++) {
        if (removal[i] === entry) {
            return true;
        }
    }
    return false;
}

function addLuceneTarget(ret, sectionName, data, removal) {
    if (!data) return;
    var all = [];
    var defaultArray = data['default'] || [];
    for (var i = 0; i < defaultArray.length; i++) {
        all.push(defaultArray[i]);
    }
    var additional = data['additional'] || [];
    for (var i = 0; i < additional.length; i++) {
        all.push(additional[i]);
    }

    var byClass = {};
    for (var i = 0; i < all.length; i++) {
        var obj = all[i];
        if (!obj) continue;
        var id = obj['id'] || '';
        if (id && isRemoved(id, removal)) continue;
        var lucenePackage = obj['lucenePackage'] || 'org.apache.lucene';

        var analyzers = obj['analyzers'] || [];
        for (var aIdx = 0; aIdx < analyzers.length; aIdx++) {
            var a = analyzers[aIdx];
            var target = a['target'] || '';
            if (!target || isRemoved(target, removal)) continue;
            var split = target.split(':');
            var cls = split[0];
            var idx = split[1].indexOf('(');
            var rule = {
                kind: 'analyzer',
                className: cls,
                methodName: split[1].substring(0, idx),
                methodDesc: split[1].substring(idx),
                lucenePackage: lucenePackage,
                mode: a['mode'] || 'wrapReturn',
                fieldArgIndex: a['fieldArgIndex'] !== undefined ? a['fieldArgIndex'] : -1,
                filterSpec: buildLuceneFilterSpec(a),
                fieldOwner: (a['fieldOwner'] || '').replace(/\./g, '/'),
                fieldName: a['fieldName'] || '',
                fieldDesc: a['fieldDesc'] || ''
            };
            if (!byClass[cls]) byClass[cls] = [];
            byClass[cls].push(rule);
        }

        var queries = obj['queries'] || [];
        for (var qIdx = 0; qIdx < queries.length; qIdx++) {
            var q = queries[qIdx];
            var target = q['target'] || '';
            if (!target || isRemoved(target, removal)) continue;
            var split = target.split(':');
            var cls = split[0];
            var idx = split[1].indexOf('(');
            var rule = {
                kind: 'query',
                className: cls,
                methodName: split[1].substring(0, idx),
                methodDesc: split[1].substring(idx),
                lucenePackage: lucenePackage,
                mode: q['mode'] || 'wrapReturn',
                callOwner: (q['callOwner'] || '').replace(/\./g, '/'),
                callName: q['callName'] || '',
                callDesc: q['callDesc'] || '',
                queryArgIndex: q['queryArgIndex'] !== undefined ? q['queryArgIndex'] : 0,
                analyzerArgIndex: q['analyzerArgIndex'] !== undefined ? q['analyzerArgIndex'] : -1,
                languagesArgIndex: q['languagesArgIndex'] !== undefined ? q['languagesArgIndex'] : -1,
                fieldsSpec: buildLuceneFieldsSpec(q['fields']),
                allowPrefix: q['allowPrefix'] !== undefined ? !!q['allowPrefix'] : true
            };
            if (!byClass[cls]) byClass[cls] = [];
            byClass[cls].push(rule);
        }
    }

    var idxCounter = 0;
    for (var clsName in byClass) {
        (function (cls, rules, key) {
            ret[key] = {
                'target': {
                    'type': 'CLASS',
                    'name': cls
                },
                'transformer': function (classNode) {
                    return transLuceneClass(classNode, rules);
                }
            };
        })(clsName, byClass[clsName], sectionName + '-' + (idxCounter++));
    }
}

function buildLuceneFilterSpec(a) {
    if (a['fieldSuffixes']) {
        return 'suffix:' + a['fieldSuffixes'].join(',');
    }
    if (a['fieldNames']) {
        return 'exact:' + a['fieldNames'].join(',');
    }
    return '';
}

function buildLuceneFieldsSpec(fields) {
    if (!fields) return '';
    var parts = [];
    for (var i = 0; i < fields.length; i++) {
        var f = fields[i];
        var name = f['name'] || '';
        var boost = f['boost'] !== undefined ? f['boost'] : 1.0;
        if (name) {
            parts.push(name + ':' + boost);
        }
    }
    return parts.join(',');
}

function getTransformerFunc(type, suffixClass) {
    type = type.toLowerCase()
    if (type === 'contains' || type === 'containsdefault')
        return transContains
    if (type === "equals")
        return transEquals
    if (type === "suffix")
        return function (method) {
            return transSuffix(method, suffixClass)
        }
    if (type === "regexp")
        return transRegExp
    if (type === "startswith")
        return transStartsWith
}
