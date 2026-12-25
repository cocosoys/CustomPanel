import { makeMap } from '@/utils/index'

// 参考https://github.com/vuejs/vue/blob/v2.6.10/src/platforms/web/server/util.js
const isAttr = makeMap(
  'accept,accept-charset,accesskey,action,align,alt,async,autocomplete,'
  + 'autofocus,autoplay,autosave,bgcolor,border,buffered,challenge,charset,'
  + 'checked,cite,class,code,codebase,color,cols,colspan,content,http-equiv,'
  + 'name,contenteditable,contextmenu,controls,coords,data,datetime,default,'
  + 'defer,dir,dirname,disabled,download,draggable,dropzone,enctype,method,for,'
  + 'form,formaction,headers,height,hidden,high,href,hreflang,http-equiv,'
  + 'icon,id,ismap,itemprop,keytype,kind,label,lang,language,list,loop,low,'
  + 'manifest,max,maxlength,media,method,GET,POST,min,multiple,email,file,'
  + 'muted,name,novalidate,open,optimum,pattern,ping,placeholder,poster,'
  + 'preload,radiogroup,readonly,rel,required,reversed,rows,rowspan,sandbox,'
  + 'scope,scoped,seamless,selected,shape,size,type,text,password,sizes,span,'
  + 'spellcheck,src,srcdoc,srclang,srcset,start,step,style,summary,tabindex,'
  + 'target,title,type,usemap,value,width,wrap'
)

/** 仅用于渲染/栅格/按钮文案的配置键，不作为 Element 控件 prop 透传 */
const SKIP_PROP_KEYS = [
  'tag', 'vModel', 'children', 'on', 'span',
  'default', 'defaultValue', 'buttonText', 'optionType',
  'showTip', 'fileSize', 'sizeUnit', 'dataType'
]

function vModel(self, dataObject, defaultValue) {
  // 父组件 v-model 的 value 落在 $attrs（本组件只声明 conf prop）：
  // 优先用它回显，否则始终渲染 defaultValue，会把用户输入重置掉。
  const bound = self.$attrs ? self.$attrs.value : undefined
  dataObject.props.value = (bound === undefined || bound === null) ? defaultValue : bound

  // 转发 Element 控件的 input / change 事件给父组件，供 v-model 与事件分发器 onChange 使用。
  dataObject.on.input = val => {
    self.$emit('input', val)
  }
  dataObject.on.change = val => {
    self.$emit('change', val)
  }
}

const componentChild = {
  'el-button': {
    default(h, conf) {
      return (conf.default !== undefined && conf.default !== null && conf.default !== '')
        ? conf.default : (conf.label || '按钮')
    }
  },
  'el-input': {
    prepend(h, conf, key) {
      return <template slot="prepend">{conf[key]}</template>
    },
    append(h, conf, key) {
      return <template slot="append">{conf[key]}</template>
    }
  },
  'el-select': {
    options(h, conf, key) {
      const list = []
      conf.options.forEach(item => {
        list.push(<el-option label={item.label} value={item.value} disabled={item.disabled}></el-option>)
      })
      return list
    }
  },
  'el-radio-group': {
    options(h, conf, key) {
      const list = []
      conf.options.forEach(item => {
        if (conf.optionType === 'button') list.push(<el-radio-button label={item.value}>{item.label}</el-radio-button>)
        else list.push(<el-radio label={item.value} border={conf.border}>{item.label}</el-radio>)
      })
      return list
    }
  },
  'el-checkbox-group': {
    options(h, conf, key) {
      const list = []
      conf.options.forEach(item => {
        if (conf.optionType === 'button') {
          list.push(<el-checkbox-button label={item.value}>{item.label}</el-checkbox-button>)
        } else {
          list.push(<el-checkbox label={item.value} border={conf.border}>{item.label}</el-checkbox>)
        }
      })
      return list
    }
  },
  'el-upload': {
    'list-type': (h, conf) => {
      const list = []
      if (conf['list-type'] === 'picture-card') {
        list.push(<i class="el-icon-plus"></i>)
      } else {
        list.push(<el-button size="small" type="primary" icon="el-icon-upload">{conf.buttonText || '点击上传'}</el-button>)
      }
      if (conf.showTip) {
        list.push(<div slot="tip" class="el-upload__tip">只能上传不超过 {conf.fileSize}{conf.sizeUnit} 的{conf.accept}文件</div>)
      }
      return list
    }
  }
}

export default {
  render(h) {
    const dataObject = {
      attrs: {},
      props: {},
      on: {},
      nativeOn: {},
      style: {}
    }
    const confClone = JSON.parse(JSON.stringify(this.conf || {}))
    const children = []

    const childObjs = componentChild[confClone.tag]
    if (childObjs) {
      Object.keys(childObjs).forEach(key => {
        const childFunc = childObjs[key]
        if (confClone[key] || (key === 'default' && confClone.tag === 'el-button')) {
          children.push(childFunc(h, confClone, key))
        }
      })
    }

    Object.keys(confClone).forEach(key => {
      const val = confClone[key]
      if (SKIP_PROP_KEYS.indexOf(key) >= 0) {
        return
      } else if (key === 'props' && val && typeof val === 'object' && !Array.isArray(val)) {
        // 级联等组件的 conf.props.props 合并为 Element 的 props 属性，不能覆盖整个 dataObject.props
        Object.keys(val).forEach(pk => {
          dataObject.props[pk] = val[pk]
        })
      } else if (key === 'style') {
        if (val && typeof val === 'object') dataObject.style = val
        else if (typeof val === 'string' && val) dataObject.attrs.style = val
      } else if (!isAttr(key)) {
        dataObject.props[key] = val
      } else {
        dataObject.attrs[key] = val
      }
    })
    if (confClone.vModel) {
      vModel(this, dataObject, confClone.defaultValue)
    }

    // 点击事件无条件绑定（不依赖 vModel）：el-button 走组件自定义 click 事件，其余控件走原生 DOM 点击，避免双触发或漏触发
    if (confClone.tag === 'el-button') {
      dataObject.on.click = ev => {
        this.$emit('click', ev)
      }
    } else {
      dataObject.nativeOn.click = ev => {
        this.$emit('click', ev)
      }
    }
    return h(this.conf.tag, dataObject, children)
  },
  props: ['conf']
}
